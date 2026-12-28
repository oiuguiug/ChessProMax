use jni::objects::{JClass, JString};
use jni::sys::jint;
use jni::JNIEnv;

#[no_mangle]
pub extern "system" fn Java_com_alpha_chesspromax_NativeBridge_rustEval(
    mut env: JNIEnv, _class: JClass, fen: JString,
) -> jint {
    let s: String = env.get_string(&fen).map(|x| x.into()).unwrap_or_default();
    let mut score: i32 = 0;
    let board = s.split(' ').next().unwrap_or("");
    let mut row: i32 = 0;
    let mut col: i32 = 0;
    for ch in board.chars() {
        if ch == '/' { row += 1; col = 0; continue; }
        if ch.is_ascii_digit() { col += ch.to_digit(10).unwrap_or(0) as i32; continue; }
        let v = match ch {
            'P'=>10,'N'=>30,'B'=>30,'R'=>50,'Q'=>90,'K'=>0,
            'p'=>-10,'n'=>-30,'b'=>-30,'r'=>-50,'q'=>-90,'k'=>0,_=>0
        };
        let cen = 7 - ((row * 2 - 7).abs() + (col * 2 - 7).abs()) / 2;
        score += v + if v > 0 { cen } else { -cen };
        col += 1;
    }
    score as jint
}
