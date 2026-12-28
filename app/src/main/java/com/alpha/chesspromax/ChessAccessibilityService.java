package com.alpha.chesspromax;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

public class ChessAccessibilityService extends AccessibilityService {
    public static volatile String lastPackage = "";
    public static volatile String lastTurnText = "";

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        if (event.getPackageName() != null) lastPackage = event.getPackageName().toString();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        StringBuilder sb = new StringBuilder();
        collect(root, sb, 0);
        if (sb.length() > 0) lastTurnText = sb.toString();
    }

    private void collect(AccessibilityNodeInfo n, StringBuilder sb, int depth) {
        if (n == null || depth > 12) return;
        CharSequence t = n.getText();
        if (t != null) sb.append(t).append(' ');
        CharSequence d = n.getContentDescription();
        if (d != null) sb.append(d).append(' ');
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), sb, depth + 1);
    }

    @Override
    public void onInterrupt() {}
}
