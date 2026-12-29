//! Android JNI bridge (`libnullgate.so`) implementing `dev.nullgate.app.vpn.NativeBridge`
//! exactly per `docs/JNI_CONTRACT.md`.

use jni::objects::{GlobalRef, JClass, JObject, JString, JValue};
use jni::sys::{jboolean, jint, jlong, jstring, JNI_FALSE, JNI_OK, JNI_TRUE, JNI_VERSION_1_6};
use jni::{JNIEnv, JavaVM};
use nullgate_core::mmap_db::write_ngdb_atomic;
use nullgate_core::rules::{compile_spec, CompileSpec};
use nullgate_core::upstream::SocketProtector;
use nullgate_core::vpn::{EngineConfig, NullgateEngine};
use nullgate_core::ENGINE_VERSION;
use serde_json::json;
use std::cell::RefCell;
use std::collections::HashMap;
use std::ffi::{c_void, CString};
use std::os::raw::c_char;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::{Arc, OnceLock, RwLock};
use std::time::Instant;

static NEXT_HANDLE: AtomicI64 = AtomicI64::new(1);

fn engine_registry() -> &'static RwLock<HashMap<i64, Arc<NullgateEngine>>> {
    static REG: OnceLock<RwLock<HashMap<i64, Arc<NullgateEngine>>>> = OnceLock::new();
    REG.get_or_init(|| RwLock::new(HashMap::new()))
}

fn get_engine(handle: jlong) -> Option<Arc<NullgateEngine>> {
    if handle <= 0 {
        return None;
    }
    engine_registry().read().ok()?.get(&handle).cloned()
}

fn get_rust_string(env: &mut JNIEnv, s: &JString) -> Option<String> {
    if s.is_null() {
        return Some(String::new());
    }
    env.get_string(s).ok().map(String::from)
}

fn to_jstring(env: &mut JNIEnv, s: &str) -> jstring {
    match env.new_string(s) {
        Ok(js) => js.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

struct DaemonThreadDetachGuard {
    vm_ptr: *mut jni::sys::JavaVM,
}

impl Drop for DaemonThreadDetachGuard {
    fn drop(&mut self) {
        if self.vm_ptr.is_null() {
            return;
        }
        unsafe {
            let vtable = *self.vm_ptr;
            if !vtable.is_null() {
                if let Some(detach) = (*vtable).DetachCurrentThread {
                    let _ = detach(self.vm_ptr);
                }
            }
        }
    }
}

thread_local! {
    static NAMED_DAEMON_ATTACH_GUARD: RefCell<Option<DaemonThreadDetachGuard>> =
        const { RefCell::new(None) };
}

/// Returns a `JNIEnv` for the calling thread, attaching Rust worker threads once as named
/// JVM daemon threads (passing `std::thread::current().name()` via `JavaVMAttachArgs`) so
/// Android ART preserves `nullgate-up-0..3` instead of renaming them to `Thread-N`, and
/// detaching cleanly via TLS drop when the worker exits.
fn get_or_attach_named_daemon_env<'a>(vm: &'a JavaVM) -> Option<JNIEnv<'a>> {
    if let Ok(env) = vm.get_env() {
        return Some(env);
    }

    let vm_ptr = vm.get_java_vm_pointer();
    if vm_ptr.is_null() {
        return None;
    }

    let thread_name = std::thread::current()
        .name()
        .and_then(|n| CString::new(n).ok());

    let mut env_ptr: *mut c_void = std::ptr::null_mut();
    let mut args = jni::sys::JavaVMAttachArgs {
        version: JNI_VERSION_1_6,
        name: thread_name
            .as_ref()
            .map_or(std::ptr::null_mut(), |c| c.as_ptr() as *mut c_char),
        group: std::ptr::null_mut(),
    };

    let attach_status = unsafe {
        let vtable = *vm_ptr;
        if vtable.is_null() {
            return None;
        }
        let attach = (*vtable).AttachCurrentThreadAsDaemon?;
        attach(
            vm_ptr,
            &mut env_ptr,
            &mut args as *mut jni::sys::JavaVMAttachArgs as *mut c_void,
        )
    };

    if attach_status != JNI_OK || env_ptr.is_null() {
        return None;
    }

    let registered = NAMED_DAEMON_ATTACH_GUARD
        .try_with(|slot| {
            *slot.borrow_mut() = Some(DaemonThreadDetachGuard { vm_ptr });
        })
        .is_ok();
    if !registered {
        // TLS is already tearing down — detach immediately so we never leak a JVM attachment.
        unsafe {
            let vtable = *vm_ptr;
            if !vtable.is_null() {
                if let Some(detach) = (*vtable).DetachCurrentThread {
                    let _ = detach(vm_ptr);
                }
            }
        }
        return None;
    }

    // Safety: `env_ptr` was returned by `AttachCurrentThreadAsDaemon` for the current thread
    // and remains valid until thread exit drops `NAMED_DAEMON_ATTACH_GUARD`.
    unsafe { JNIEnv::from_raw(env_ptr as *mut jni::sys::JNIEnv).ok() }
}

struct JniSocketProtector {
    vm: JavaVM,
    protector: GlobalRef,
}

impl SocketProtector for JniSocketProtector {
    fn protect_fd(&self, fd: i32) -> bool {
        let Some(mut env) = get_or_attach_named_daemon_env(&self.vm) else {
            return false;
        };
        env.with_local_frame(8, |env| -> jni::errors::Result<bool> {
            let res = env.call_method(
                self.protector.as_obj(),
                "protectFd",
                "(I)Z",
                &[JValue::Int(fd)],
            );
            if env.exception_check().unwrap_or(false) {
                let _ = env.exception_clear();
                return Ok(false);
            }
            match res {
                Ok(val) => Ok(val.z().unwrap_or(false)),
                Err(_) => Ok(false),
            }
        })
        .unwrap_or(false)
    }
}

#[no_mangle]
pub extern "system" fn Java_dev_nullgate_app_vpn_NativeBridge_nativeVersion(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| to_jstring(&mut env, ENGINE_VERSION)))
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_dev_nullgate_app_vpn_NativeBridge_nativeCompileLists(
    mut env: JNIEnv,
    _class: JClass,
    spec_json: JString,
    out_ngdb_path: JString,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let start = Instant::now();
        let Some(spec_str) = get_rust_string(&mut env, &spec_json) else {
            return to_jstring(
                &mut env,
                &json!({"ok": false, "error": "invalid specJson string"}).to_string(),
            );
        };
        let Some(out_path) = get_rust_string(&mut env, &out_ngdb_path) else {
            return to_jstring(
                &mut env,
                &json!({"ok": false, "error": "invalid outNgdbPath string"}).to_string(),
            );
        };
        if out_path.is_empty() {
            return to_jstring(
                &mut env,
                &json!({"ok": false, "error": "outNgdbPath must not be empty"}).to_string(),
            );
        }

        let spec: CompileSpec = match serde_json::from_str(&spec_str) {
            Ok(s) => s,
            Err(e) => {
                return to_jstring(
                    &mut env,
                    &json!({"ok": false, "error": format!("invalid specJson: {e}")}).to_string(),
                );
            }
        };

        let db = match compile_spec(&spec) {
            Ok(d) => d,
            Err(e) => {
                return to_jstring(
                    &mut env,
                    &json!({"ok": false, "error": format!("compile failed: {e}")}).to_string(),
                );
            }
        };

        let file_bytes = match write_ngdb_atomic(&db, &out_path) {
            Ok(b) => b,
            Err(e) => {
                return to_jstring(
                    &mut env,
                    &json!({"ok": false, "error": format!("ngdb write failed: {e}")}).to_string(),
                );
            }
        };

        let compile_ms = start.elapsed().as_millis() as u64;
        let result = json!({
            "ok": true,
            "rules": db.entry_count(),
            "file_bytes": file_bytes,
            "compile_ms": compile_ms
        });
        to_jstring(&mut env, &result.to_string())
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_dev_nullgate_app_vpn_NativeBridge_nativeCreateEngine(
    mut env: JNIEnv,
    _class: JClass,
    ngdb_path: JString,
    config_json: JString,
) -> jlong {
    catch_unwind(AssertUnwindSafe(|| {
        let Some(path_str) = get_rust_string(&mut env, &ngdb_path) else {
            return 0;
        };
        let Some(cfg_str) = get_rust_string(&mut env, &config_json) else {
            return 0;
        };

        let config: EngineConfig = if cfg_str.trim().is_empty() {
            EngineConfig::default()
        } else {
            match serde_json::from_str(&cfg_str) {
                Ok(c) => c,
                Err(_) => return 0,
            }
        };

        let Ok(engine) = NullgateEngine::open_mmap_or_empty(&path_str, config) else {
            return 0;
        };

        let id = NEXT_HANDLE.fetch_add(1, Ordering::Relaxed);
        let Ok(mut reg) = engine_registry().write() else {
            return 0;
        };
        reg.insert(id, Arc::new(engine));
        id
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_dev_nullgate_app_vpn_NativeBridge_nativeDestroyEngine(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if handle <= 0 {
            return;
        }
        let removed = engine_registry()
            .write()
            .ok()
            .and_then(|mut reg| reg.remove(&handle));
        if let Some(engine) = removed {
            engine.stop_vpn_loop();
        }
    }));
}

#[no_mangle]
pub extern "system" fn Java_dev_nullgate_app_vpn_NativeBridge_nativeReloadDb(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    ngdb_path: JString,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(|| {
        let Some(engine) = get_engine(handle) else {
            return JNI_FALSE;
        };
        let Some(path_str) = get_rust_string(&mut env, &ngdb_path) else {
            return JNI_FALSE;
        };
        if path_str.is_empty() {
            engine.swap_db(nullgate_core::mmap_db::RuleDb::empty());
            return JNI_TRUE;
        }
        match engine.reload_db_mmap(&path_str) {
            Ok(()) => JNI_TRUE,
            Err(_) => JNI_FALSE,
        }
    }))
    .unwrap_or(JNI_FALSE)
}

#[no_mangle]
pub extern "system" fn Java_dev_nullgate_app_vpn_NativeBridge_nativeUpdateConfig(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    config_json: JString,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(|| {
        let Some(engine) = get_engine(handle) else {
            return JNI_FALSE;
        };
        let Some(cfg_str) = get_rust_string(&mut env, &config_json) else {
            return JNI_FALSE;
        };
        let Ok(cfg) = serde_json::from_str::<EngineConfig>(&cfg_str) else {
            return JNI_FALSE;
        };
        engine.update_config(cfg);
        JNI_TRUE
    }))
    .unwrap_or(JNI_FALSE)
}

#[no_mangle]
pub extern "system" fn Java_dev_nullgate_app_vpn_NativeBridge_nativeStartVpnLoop(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    tun_fd: jint,
    protector: JObject,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let Some(engine) = get_engine(handle) else {
            return -10;
        };
        if tun_fd < 0 || protector.is_null() {
            return -11;
        }
        let Ok(vm) = env.get_java_vm() else {
            return -12;
        };
        let Ok(global_protector) = env.new_global_ref(protector) else {
            return -13;
        };
        let jni_protector = Arc::new(JniSocketProtector {
            vm,
            protector: global_protector,
        });
        engine.run_vpn_loop(tun_fd, jni_protector)
    }))
    .unwrap_or(-99)
}

#[no_mangle]
pub extern "system" fn Java_dev_nullgate_app_vpn_NativeBridge_nativeStopVpnLoop(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if let Some(engine) = get_engine(handle) {
            engine.stop_vpn_loop();
        }
    }));
}

#[no_mangle]
pub extern "system" fn Java_dev_nullgate_app_vpn_NativeBridge_nativeOnNetworkChanged(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if let Some(engine) = get_engine(handle) {
            engine.on_network_changed();
        }
    }));
}

#[no_mangle]
pub extern "system" fn Java_dev_nullgate_app_vpn_NativeBridge_nativeFlushCache(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if let Some(engine) = get_engine(handle) {
            engine.flush_cache();
        }
    }));
}

#[no_mangle]
pub extern "system" fn Java_dev_nullgate_app_vpn_NativeBridge_nativeDrainAnalyticsJson(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    max_events: jint,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let Some(engine) = get_engine(handle) else {
            return to_jstring(&mut env, "{}");
        };
        let cap = max_events.max(0) as usize;
        let json_str = engine.drain_analytics_json(cap);
        to_jstring(&mut env, &json_str)
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_dev_nullgate_app_vpn_NativeBridge_nativeLookupDomain(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    domain: JString,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let Some(engine) = get_engine(handle) else {
            return to_jstring(
                &mut env,
                &json!({
                    "blocked": false,
                    "matched": false,
                    "wildcard": false,
                    "list_id": -1,
                    "list_name": ""
                })
                .to_string(),
            );
        };
        let Some(dom_str) = get_rust_string(&mut env, &domain) else {
            return to_jstring(&mut env, "{}");
        };
        let (res, list_name) = engine.lookup_domain(&dom_str);
        let payload = json!({
            "blocked": res.blocked,
            "matched": res.matched,
            "wildcard": res.wildcard,
            "list_id": res.list_id.map(|id| id as i32).unwrap_or(-1),
            "list_name": list_name
        });
        to_jstring(&mut env, &payload.to_string())
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::ffi::CStr;
    use std::sync::atomic::{AtomicBool, AtomicUsize};
    use std::sync::Mutex;

    static MOCK_ATTACHED: AtomicBool = AtomicBool::new(false);
    static MOCK_ATTACH_CALLS: AtomicUsize = AtomicUsize::new(0);
    static MOCK_DETACH_CALLS: AtomicUsize = AtomicUsize::new(0);
    static MOCK_ATTACH_VERSION: AtomicI64 = AtomicI64::new(0);
    static MOCK_ATTACH_GROUP_NULL: AtomicBool = AtomicBool::new(false);
    static MOCK_ATTACHED_NAME: OnceLock<Mutex<Option<String>>> = OnceLock::new();
    static mut MOCK_FAKE_ENV: usize = 0x1234;

    unsafe extern "system" fn mock_get_env(
        _vm: *mut jni::sys::JavaVM,
        penv: *mut *mut c_void,
        _version: jint,
    ) -> jint {
        if MOCK_ATTACHED.load(Ordering::SeqCst) {
            *penv = std::ptr::addr_of_mut!(MOCK_FAKE_ENV) as *mut c_void;
            JNI_OK
        } else {
            *penv = std::ptr::null_mut();
            jni::sys::JNI_EDETACHED
        }
    }

    unsafe extern "system" fn mock_attach_daemon(
        _vm: *mut jni::sys::JavaVM,
        penv: *mut *mut c_void,
        args: *mut c_void,
    ) -> jint {
        MOCK_ATTACH_CALLS.fetch_add(1, Ordering::SeqCst);
        if !args.is_null() {
            let attach_args = &*(args as *const jni::sys::JavaVMAttachArgs);
            MOCK_ATTACH_VERSION.store(attach_args.version as i64, Ordering::SeqCst);
            MOCK_ATTACH_GROUP_NULL.store(attach_args.group.is_null(), Ordering::SeqCst);
            let name = if attach_args.name.is_null() {
                None
            } else {
                Some(
                    CStr::from_ptr(attach_args.name)
                        .to_string_lossy()
                        .into_owned(),
                )
            };
            if let Ok(mut guard) = MOCK_ATTACHED_NAME.get_or_init(|| Mutex::new(None)).lock() {
                *guard = name;
            }
        }
        MOCK_ATTACHED.store(true, Ordering::SeqCst);
        *penv = std::ptr::addr_of_mut!(MOCK_FAKE_ENV) as *mut c_void;
        JNI_OK
    }

    unsafe extern "system" fn mock_detach(_vm: *mut jni::sys::JavaVM) -> jint {
        MOCK_DETACH_CALLS.fetch_add(1, Ordering::SeqCst);
        MOCK_ATTACHED.store(false, Ordering::SeqCst);
        JNI_OK
    }

    #[test]
    fn named_daemon_attach_preserves_worker_name_reuses_env_and_detaches_on_exit() {
        MOCK_ATTACHED.store(false, Ordering::SeqCst);
        MOCK_ATTACH_CALLS.store(0, Ordering::SeqCst);
        MOCK_DETACH_CALLS.store(0, Ordering::SeqCst);
        MOCK_ATTACH_VERSION.store(0, Ordering::SeqCst);
        MOCK_ATTACH_GROUP_NULL.store(false, Ordering::SeqCst);
        if let Ok(mut guard) = MOCK_ATTACHED_NAME.get_or_init(|| Mutex::new(None)).lock() {
            *guard = None;
        }

        let vtable = Box::new(jni::sys::JNIInvokeInterface_ {
            reserved0: std::ptr::null_mut(),
            reserved1: std::ptr::null_mut(),
            reserved2: std::ptr::null_mut(),
            DestroyJavaVM: None,
            AttachCurrentThread: None,
            DetachCurrentThread: Some(mock_detach),
            GetEnv: Some(mock_get_env),
            AttachCurrentThreadAsDaemon: Some(mock_attach_daemon),
        });
        let vtable_ptr: *const jni::sys::JNIInvokeInterface_ = Box::into_raw(vtable);
        let mut fake_vm: jni::sys::JavaVM = vtable_ptr;
        let vm_ptr: *mut jni::sys::JavaVM = &mut fake_vm;
        let vm_addr = vm_ptr as usize;

        let handle = std::thread::Builder::new()
            .name("nullgate-up-0".to_string())
            .spawn(move || {
                let vm = unsafe { JavaVM::from_raw(vm_addr as *mut jni::sys::JavaVM) }
                    .expect("mock JavaVM");
                assert!(get_or_attach_named_daemon_env(&vm).is_some());
                assert!(get_or_attach_named_daemon_env(&vm).is_some());
            })
            .expect("spawn worker");
        handle.join().expect("worker join");

        // Reclaim mock vtable after worker has detached and exited.
        unsafe {
            drop(Box::from_raw(vtable_ptr as *mut jni::sys::JNIInvokeInterface_));
        }

        assert_eq!(MOCK_ATTACH_CALLS.load(Ordering::SeqCst), 1);
        assert_eq!(MOCK_DETACH_CALLS.load(Ordering::SeqCst), 1);
        assert_eq!(MOCK_ATTACH_VERSION.load(Ordering::SeqCst), JNI_VERSION_1_6 as i64);
        assert!(MOCK_ATTACH_GROUP_NULL.load(Ordering::SeqCst));
        let recorded = MOCK_ATTACHED_NAME
            .get_or_init(|| Mutex::new(None))
            .lock()
            .expect("lock")
            .clone();
        assert_eq!(recorded.as_deref(), Some("nullgate-up-0"));
    }
}
