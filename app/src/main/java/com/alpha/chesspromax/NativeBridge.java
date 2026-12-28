package com.alpha.chesspromax;

public final class NativeBridge {
    static {
        System.loadLibrary("nativeeval");
        try { System.loadLibrary("rusteval"); } catch (Throwable ignored) {}
    }
    private NativeBridge() {}
    public static native int[] detectBoard(int[] px, int w, int h, int minSize);
    public static native int[] sampleBoard(int[] px, int w, int h, int left, int top, int size);
    public static native String sha256Hex(byte[] data);
    public static native int rustEval(String fen);
}
