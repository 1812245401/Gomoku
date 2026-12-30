// The editor and the search must agree about Renju. Use the same candidate map as KataGomo.
#include <jni.h>
#include <cstdint>
#include "rules_detail.h"

extern "C" JNIEXPORT void JNICALL
Java_com_gomoku_RenjuRules_fill(JNIEnv* env, jclass, jbyteArray cells, jbyteArray output) {
    constexpr int n = 15;
    if (env->GetArrayLength(cells) != n*n || env->GetArrayLength(output) != n*n) return;
    jbyte board[n*n];
    uint8_t mask[n*n];
    env->GetByteArrayRegion(cells, 0, n*n, board);
    if (env->ExceptionCheck()) return;
    CForbiddenPointFinder finder(n, false);
    loadPosition(finder, board);
    describeForbidden(finder, mask);
    env->SetByteArrayRegion(output, 0, n*n, reinterpret_cast<const jbyte*>(mask));
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_gomoku_RenjuRules_checkPoint(JNIEnv* env, jclass, jbyteArray cells, jint point) {
    jbyte board[225];
    if (point < 0 || point >= 225 || env->GetArrayLength(cells) != 225) return JNI_FALSE;
    env->GetByteArrayRegion(cells, 0, 225, board);
    if (env->ExceptionCheck()) return JNI_FALSE;
    return forbiddenAt(board, point) ? JNI_TRUE : JNI_FALSE;
}
