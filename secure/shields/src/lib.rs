// Only the signed APK's precompiled rules are ever deserialized.
use adblock::{request::Request, Engine};
use jni::{
    objects::{JByteArray, JObject, JString},
    sys::jboolean,
    JNIEnv,
};
use std::sync::OnceLock;

static ENGINE: OnceLock<Engine> = OnceLock::new();

#[no_mangle]
pub extern "system" fn Java_app_secure_browser_Shields_initialize(
    env: JNIEnv,
    _: JObject,
    data: JByteArray,
) -> jboolean {
    if ENGINE.get().is_some() { return 1; }
    let Ok(bytes) = env.convert_byte_array(data) else { return 0; };
    let mut engine = Engine::default();
    if engine.deserialize(&bytes).is_err() { return 0; }
    let _ = ENGINE.set(engine);
    1
}

#[no_mangle]
pub extern "system" fn Java_app_secure_browser_Shields_matches(
    mut env: JNIEnv,
    _: JObject,
    url: JString,
    origin: JString,
    kind: JString,
    method: JString,
) -> jboolean {
    let Some(engine) = ENGINE.get() else { return 0; };
    let mut read = |s: &JString| env.get_string(s).ok().map(String::from);
    let (Some(url), Some(origin), Some(kind), Some(method)) =
        (read(&url), read(&origin), read(&kind), read(&method)) else { return 0; };
    Request::new(&url, &origin, &kind, &method)
        .is_ok_and(|request| engine.check_network_request(&request).should_block()) as jboolean
}
