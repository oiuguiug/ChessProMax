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

    public static int evalBoardLocal(String fen) {
        if (fen == null || fen.isEmpty()) return 0;
        String board = fen.split(" ")[0];
        int score = 0, row = 0, col = 0;
        for (int i = 0; i < board.length(); i++) {
            char c = board.charAt(i);
            if (c == '/') { row++; col = 0; continue; }
            if (c >= '1' && c <= '8') { col += (c - '0'); continue; }
            int v = 0;
            switch (c) {
                case 'P': v = 10; break; case 'N': v = 30; break; case 'B': v = 30; break;
                case 'R': v = 50; break; case 'Q': v = 90; break;
                case 'p': v = -10; break; case 'n': v = -30; break; case 'b': v = -30; break;
                case 'r': v = -50; break; case 'q': v = -90; break;
            }
            int cen = 7 - (Math.abs(row * 2 - 7) + Math.abs(col * 2 - 7)) / 2;
            score += v + (v > 0 ? cen : -cen);
            col++;
        }
        return score;
    }
}
