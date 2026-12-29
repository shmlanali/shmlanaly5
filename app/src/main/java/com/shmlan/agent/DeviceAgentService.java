package com.shmlan.agent;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DeviceAgentService extends AccessibilityService {
    public static final String ACTION_COMMAND = "com.shmlan.agent.COMMAND";
    public static final String ACTION_RESULT = "com.shmlan.agent.RESULT";
    public static final String EXTRA_COMMAND = "command";
    public static final String EXTRA_MESSAGE = "message";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private BroadcastReceiver commandReceiver;
    private WindowManager windowManager;
    private View approvalOverlay;
    private View floatingOverlay;
    private String pendingCommand;
    private boolean receiverRegistered = false;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        registerCommandReceiver();
        showFloatingLauncher();
        sendResult("خدمة SHAMLAN Agent متصلة. أصبح التحكم الفعلي متاحاً.");
    }


    private void showFloatingLauncher() {
        if (windowManager == null || floatingOverlay != null) return;
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(7), dp(5), dp(7), dp(5));
        bar.setBackground(background(Color.rgb(16, 28, 39), 24, Color.rgb(114, 228, 194), 1));

        Button agent = new Button(this);
        agent.setText("SHAMLAN");
        agent.setTextSize(11);
        agent.setAllCaps(false);
        agent.setTextColor(Color.WHITE);
        agent.setBackground(background(Color.rgb(31, 52, 67), 18, Color.TRANSPARENT, 0));
        bar.addView(agent, new LinearLayout.LayoutParams(dp(104), dp(42)));
        agent.setOnClickListener(v -> {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
        });

        Button gemini = new Button(this);
        gemini.setText("Gemini");
        gemini.setTextSize(11);
        gemini.setAllCaps(false);
        gemini.setTextColor(Color.rgb(9, 13, 19));
        gemini.setBackground(background(Color.rgb(114, 228, 194), 18, Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(86), dp(42));
        gp.leftMargin = dp(6);
        bar.addView(gemini, gp);
        gemini.setOnClickListener(v -> {
            try {
                Intent launch = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.bard");
                if (launch == null) {
                    sendResult("تطبيق Gemini غير مثبت أو غير ظاهر للنظام.");
                    return;
                }
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
                sendResult("افتح Gemini Live وابدأ مشاركة الشاشة بنفسك.");
            } catch (Exception e) {
                sendResult("تعذر فتح Gemini؛ افتحه يدوياً.");
            }
        });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(8);
        try {
            windowManager.addView(bar, lp);
            floatingOverlay = bar;
        } catch (Exception e) {
            sendResult("تعذر إظهار زر SHAMLAN العائم على هذا الجهاز.");
        }
    }

    private void removeFloatingLauncher() {
        if (floatingOverlay != null && windowManager != null) {
            try { windowManager.removeView(floatingOverlay); } catch (Exception ignored) { }
            floatingOverlay = null;
        }
    }

    private void registerCommandReceiver() {
        if (receiverRegistered) return;
        commandReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null || !ACTION_COMMAND.equals(intent.getAction())) return;
                String command = intent.getStringExtra(EXTRA_COMMAND);
                if (command != null && !command.trim().isEmpty()) handleCommand(command.trim());
            }
        };
        IntentFilter filter = new IntentFilter(ACTION_COMMAND);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(commandReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(commandReceiver, filter);
        }
        receiverRegistered = true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // The service reads the active window only when a user-started task requests it.
    }

    @Override
    public void onInterrupt() {
        sendResult("تم إيقاف تفاعل خدمة التحكم مؤقتاً بواسطة النظام.");
    }

    @Override
    public void onDestroy() {
        removeApprovalOverlay();
        if (receiverRegistered && commandReceiver != null) {
            try { unregisterReceiver(commandReceiver); } catch (Exception ignored) { }
        }
        super.onDestroy();
    }

    private void handleCommand(String command) {
        String normalized = normalize(command);
        if (requiresManualSystemAction(normalized)) {
            sendResult("هذا الإجراء يتطلب تدخلك المباشر في واجهة Android أو إدخال بيانات اعتماد. لم أحاول تجاوزه: " + command);
            return;
        }
        if (isHighImpact(normalized)) {
            showApprovalOverlay(command);
            return;
        }
        executeSequence(command);
    }

    private boolean requiresManualSystemAction(String value) {
        return containsAny(value,
                "كلمة المرور", "كلمه المرور", "الرقم السري", "رمز التحقق", "رمز otp",
                "one time password", "passcode", "biometric", "بصمة", "تجاوز الحماية",
                "منح صلاحية", "grant permission", "تفعيل مسؤول الجهاز", "device admin",
                "السماح بالوصول الكامل", "تثبيت تطبيقات غير معروفة", "unknown apps");
    }

    private boolean isHighImpact(String value) {
        return containsAny(value,
                "ارسل", "إرسال", "ارسال", "send", "submit", "اضغط ارسال", "اضغط إرسال",
                "احذف", "حذف", "امسح", "delete", "remove",
                "شراء", "اشتري", "ادفع", "دفع", "payment", "purchase", "checkout",
                "تحويل", "حوّل", "حول مبلغ", "transfer", "نشر", "انشر", "publish", "post",
                "شارك", "مشاركة", "share", "رفع الملف", "upload",
                "الغاء الحساب", "إلغاء الحساب", "تسجيل الخروج", "سجل خروج", "uninstall");
    }

    private boolean containsAny(String value, String... terms) {
        for (String term : terms) if (value.contains(normalize(term))) return true;
        return false;
    }

    private String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
                .replace('ى', 'ي').trim();
    }

    private void showApprovalOverlay(String command) {
        removeApprovalOverlay();
        pendingCommand = command;

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(16));
        panel.setBackground(background(Color.rgb(20, 29, 40), 18, Color.rgb(240, 176, 90), 2));

        TextView brand = new TextView(this);
        brand.setText("SHAMLAN AGENT   •   موافقة مطلوبة");
        brand.setTextColor(Color.rgb(255, 199, 122));
        brand.setTextSize(13);
        brand.setTypeface(null, 1);
        panel.addView(brand);

        TextView title = new TextView(this);
        title.setText("هذا الأمر قد يغيّر بياناتك أو يرسل شيئاً للآخرين.");
        title.setTextColor(Color.WHITE);
        title.setTextSize(15);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(-1, -2);
        titleLp.topMargin = dp(9);
        panel.addView(title, titleLp);

        TextView detail = new TextView(this);
        detail.setText(command);
        detail.setTextColor(Color.rgb(194, 207, 218));
        detail.setTextSize(13);
        LinearLayout.LayoutParams detailLp = new LinearLayout.LayoutParams(-1, -2);
        detailLp.topMargin = dp(8);
        panel.addView(detail, detailLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(-1, dp(46));
        actionsLp.topMargin = dp(14);
        panel.addView(actions, actionsLp);

        Button approve = new Button(this);
        approve.setText("موافقة وتنفيذ");
        approve.setAllCaps(false);
        approve.setTextColor(Color.rgb(9, 17, 20));
        approve.setBackground(background(Color.rgb(114, 228, 194), 12, Color.TRANSPARENT, 0));
        actions.addView(approve, new LinearLayout.LayoutParams(0, -1, 1));

        Button cancel = new Button(this);
        cancel.setText("إلغاء");
        cancel.setAllCaps(false);
        cancel.setTextColor(Color.WHITE);
        cancel.setBackground(background(Color.rgb(55, 66, 79), 12, Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(0, -1, 1);
        cancelLp.leftMargin = dp(8);
        actions.addView(cancel, cancelLp);

        approve.setOnClickListener(v -> {
            String approvedCommand = pendingCommand;
            removeApprovalOverlay();
            pendingCommand = null;
            if (approvedCommand != null) {
                sendResult("تمت الموافقة على المهمة الحساسة. بدء التنفيذ.");
                executeSequence(approvedCommand);
            }
        });
        cancel.setOnClickListener(v -> {
            removeApprovalOverlay();
            pendingCommand = null;
            sendResult("ألغيت المهمة الحساسة. لم يتم تنفيذها.");
        });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(24);
        try {
            windowManager.addView(panel, lp);
            approvalOverlay = panel;
            sendResult("توقفت المهمة بانتظار موافقتك الظاهرة على الشاشة.");
        } catch (Exception e) {
            pendingCommand = null;
            sendResult("تعذر عرض نافذة الموافقة؛ أوقفت المهمة احتياطياً ولم أنفذها.");
        }
    }

    private void removeApprovalOverlay() {
        if (approvalOverlay != null && windowManager != null) {
            try { windowManager.removeView(approvalOverlay); } catch (Exception ignored) { }
            approvalOverlay = null;
        }
    }

    private GradientDrawable background(int color, int radius, int stroke, int width) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (width > 0) d.setStroke(dp(width), stroke);
        return d;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void executeSequence(String command) {
        String prepared = command.replaceAll("(?i)\\s+وبعدها\\s+", " ثم ")
                .replaceAll("(?i)\\s+بعد ذلك\\s+", " ثم ")
                .replaceAll("(?i)\\s+وابحث عن\\s+", " ثم ابحث عن ");
        String[] raw = prepared.split("\\s+ثم\\s+");
        List<String> steps = new ArrayList<>();
        for (String item : raw) if (!item.trim().isEmpty()) steps.add(item.trim());
        runStep(steps, 0);
    }

    private void runStep(List<String> steps, int index) {
        if (index >= steps.size()) {
            sendResult("اكتملت خطوات المهمة التي أمكن تنفيذها.");
            return;
        }
        String step = steps.get(index);
        boolean last = index == steps.size() - 1;
        executeSingle(step);
        if (!last) {
            handler.postDelayed(() -> runStep(steps, index + 1), 1100);
        }
    }

    private void executeSingle(String command) {
        String value = normalize(command);

        if (containsAny(value, "اقرا الشاشة", "اقرأ الشاشة", "اعرض الشاشة", "ما الذي يظهر")) {
            sendResult(readActiveScreen());
            return;
        }
        if (containsAny(value, "ارجع", "رجوع", "للخلف", "back")) {
            sendResult(performGlobalAction(GLOBAL_ACTION_BACK) ? "تم الرجوع." : "تعذر تنفيذ الرجوع.");
            return;
        }
        if (containsAny(value, "الشاشة الرئيسية", "اذهب للرئيسية", "الرئيسية", "home")) {
            sendResult(performGlobalAction(GLOBAL_ACTION_HOME) ? "تم فتح الشاشة الرئيسية." : "تعذر فتح الرئيسية.");
            return;
        }
        if (containsAny(value, "التطبيقات الأخيرة", "التطبيقات المفتوحة", "recent apps")) {
            sendResult(performGlobalAction(GLOBAL_ACTION_RECENTS) ? "تم عرض التطبيقات الأخيرة." : "تعذر عرض التطبيقات.");
            return;
        }
        if (containsAny(value, "الاشعارات", "الإشعارات", "notification shade")) {
            sendResult(performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) ? "تم فتح لوحة الإشعارات." : "تعذر فتح الإشعارات.");
            return;
        }
        if (containsAny(value, "الاعدادات السريعة", "الإعدادات السريعة", "quick settings")) {
            sendResult(performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS) ? "تم فتح الإعدادات السريعة." : "تعذر فتحها.");
            return;
        }
        if (containsAny(value, "مرر للاسفل", "مرر للأسفل", "اسحب للاسفل", "انزل")) {
            sendResult(scrollScreen(true) ? "تم التمرير للأسفل." : "تعذر التمرير في هذه الشاشة.");
            return;
        }
        if (containsAny(value, "مرر للاعلى", "مرر للأعلى", "اسحب للاعلى", "اصعد")) {
            sendResult(scrollScreen(false) ? "تم التمرير للأعلى." : "تعذر التمرير في هذه الشاشة.");
            return;
        }

        Matcher coordinate = Pattern.compile("(?i)(?:انقر|المس|tap)\\s*(?:عند)?\\s*(\\d{1,4})\\s*[,، ]\\s*(\\d{1,4})").matcher(command);
        if (coordinate.find()) {
            int x = Integer.parseInt(coordinate.group(1));
            int y = Integer.parseInt(coordinate.group(2));
            sendResult(tap(x, y) ? "تم تنفيذ النقر بالإحداثيات." : "تعذر تنفيذ النقر.");
            return;
        }

        if (value.startsWith("افتح ") || value.startsWith("شغل ") || value.startsWith("شغّل ")) {
            String target = command.replaceFirst("^(افتح|شغل|شغّل)\\s+", "").trim();
            int cut = target.indexOf(" ثم ");
            if (cut > 0) target = target.substring(0, cut).trim();
            sendResult(openApp(target) ? "تم فتح: " + target : "لم أجد تطبيقاً مطابقاً للاسم: " + target);
            return;
        }

        if (value.startsWith("اضغط ") || value.startsWith("انقر على ") || value.startsWith("المس ")) {
            String target = command.replaceFirst("^(اضغط|انقر على|المس)\\s+", "").trim();
            boolean done = clickByText(target);
            sendResult(done ? "ضغطت على العنصر: " + target : "لم أعثر على عنصر ظاهر باسم: " + target);
            return;
        }

        if (value.startsWith("ابحث عن ") || value.startsWith("ابحث ")) {
            String query = command.replaceFirst("^(ابحث عن|ابحث)\\s*", "").trim();
            searchFor(query);
            return;
        }

        if (value.startsWith("اكتب ") || value.startsWith("ادخل ") || value.startsWith("أدخل ")) {
            String toType = command.replaceFirst("^(اكتب|ادخل|أدخل)\\s*", "");
            sendResult(typeIntoFocusedField(toType) ? "تم إدخال النص." : "لم أعثر على حقل كتابة نشط. افتح الحقل أولاً ثم أعد الأمر.");
            return;
        }

        if (value.equals("توقف") || value.equals("الغاء المهمة") || value.equals("إلغاء المهمة")) {
            handler.removeCallbacksAndMessages(null);
            sendResult("تم إيقاف الخطوات المجدولة.");
            return;
        }

        if (openApp(command)) {
            sendResult("فتحت التطبيق المطلوب.");
            return;
        }

        if (clickByText(command)) {
            sendResult("تم الضغط على العنصر المطابق.");
            return;
        }
        sendResult("لم أفهم هذا الأمر محلياً بعد. جرّب: افتح YouTube، اقرأ الشاشة، اضغط بحث، اكتب نصاً، مرر للأسفل، أو ارجع.");
    }

    private boolean openApp(String target) {
        String key = normalize(target);
        if (key.isEmpty()) return false;

        if (key.contains("اعدادات") || key.equals("settings")) {
            Intent i = new Intent(Settings.ACTION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        }

        String[] aliases = {
                "youtube|com.google.android.youtube",
                "يوتيوب|com.google.android.youtube",
                "whatsapp|com.whatsapp",
                "واتساب|com.whatsapp",
                "واتس اب|com.whatsapp",
                "gmail|com.google.android.gm",
                "جيميل|com.google.android.gm",
                "instagram|com.instagram.android",
                "انستغرام|com.instagram.android",
                "انستجرام|com.instagram.android",
                "spotify|com.spotify.music",
                "سبوتيفاي|com.spotify.music",
                "google maps|com.google.android.apps.maps",
                "خرائط|com.google.android.apps.maps",
                "chrome|com.android.chrome",
                "كروم|com.android.chrome"
        };
        for (String alias : aliases) {
            String[] pair = alias.split("\\|");
            if (key.contains(normalize(pair[0]))) {
                if (launchPackage(pair[1])) return true;
            }
        }

        PackageManager pm = getPackageManager();
        try {
            List<ApplicationInfo> apps = pm.getInstalledApplications(PackageManager.GET_META_DATA);
            for (ApplicationInfo app : apps) {
                CharSequence label = pm.getApplicationLabel(app);
                String appName = normalize(label == null ? "" : label.toString());
                if (!appName.isEmpty() && (appName.contains(key) || key.contains(appName))) {
                    if (launchPackage(app.packageName)) return true;
                }
            }
        } catch (Exception ignored) { }
        return false;
    }

    private boolean launchPackage(String packageName) {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(packageName);
            if (launch == null) return false;
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean clickByText(String target) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || target == null || target.trim().isEmpty()) return false;
        return findAndClick(root, normalize(target));
    }

    private boolean findAndClick(AccessibilityNodeInfo node, String target) {
        if (node == null) return false;
        CharSequence text = node.getText();
        CharSequence description = node.getContentDescription();
        String visible = normalize(text == null ? "" : text.toString());
        String desc = normalize(description == null ? "" : description.toString());
        if ((!visible.isEmpty() && (visible.equals(target) || visible.contains(target)))
                || (!desc.isEmpty() && (desc.equals(target) || desc.contains(target)))) {
            AccessibilityNodeInfo current = node;
            for (int depth = 0; current != null && depth < 8; depth++) {
                if (current.isClickable() && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                current = current.getParent();
            }
            if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            if (findAndClick(node.getChild(i), target)) return true;
        }
        return false;
    }

    private boolean typeIntoFocusedField(String value) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        AccessibilityNodeInfo field = findEditable(root, true);
        if (field == null) field = findEditable(root, false);
        if (field == null) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo node, boolean focusedOnly) {
        if (node == null) return null;
        if (node.isEditable() && (!focusedOnly || node.isFocused())) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findEditable(node.getChild(i), focusedOnly);
            if (found != null) return found;
        }
        return null;
    }

    private void searchFor(String query) {
        boolean tapped = clickByText("بحث");
        if (!tapped) tapped = clickByText("Search");
        if (!tapped) tapped = clickByText("ابحث");
        final boolean searchFieldOpened = tapped;
        handler.postDelayed(() -> {
            boolean typed = typeIntoFocusedField(query);
            sendResult(typed
                    ? "أدخلت عبارة البحث: " + query + (searchFieldOpened ? " — اضغط زر البحث لإكمالها إذا لم يبدأ البحث تلقائياً." : "")
                    : "لم أعثر على حقل بحث. اضغط داخله أولاً ثم أعد الأمر.");
        }, tapped ? 500 : 100);
    }

    private String readActiveScreen() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return "لا توجد نافذة نشطة يمكن قراءتها الآن.";
        StringBuilder out = new StringBuilder("النص الظاهر على الشاشة:\n");
        collectText(root, out, 0);
        if (out.length() <= "النص الظاهر على الشاشة:\n".length()) return "لم تعرض الشاشة نصوصاً قابلة للقراءة.";
        if (out.length() > 3600) out.setLength(3600);
        return out.toString();
    }

    private void collectText(AccessibilityNodeInfo node, StringBuilder out, int depth) {
        if (node == null || depth > 35 || out.length() > 3600) return;
        CharSequence t = node.getText();
        CharSequence d = node.getContentDescription();
        if (t != null && !t.toString().trim().isEmpty()) {
            out.append("• ").append(t.toString().trim()).append('\n');
        } else if (d != null && !d.toString().trim().isEmpty()) {
            out.append("• ").append(d.toString().trim()).append('\n');
        }
        for (int i = 0; i < node.getChildCount(); i++) collectText(node.getChild(i), out, depth + 1);
    }

    private boolean scrollScreen(boolean down) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        AccessibilityNodeInfo scrollable = findScrollable(root);
        if (scrollable != null) {
            int action = down ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
            if (scrollable.performAction(action)) return true;
        }
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        return swipe(width / 2f, down ? height * 0.78f : height * 0.28f,
                width / 2f, down ? height * 0.28f : height * 0.78f);
    }

    private AccessibilityNodeInfo findScrollable(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isScrollable()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findScrollable(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    private boolean tap(float x, float y) {
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 90)).build();
        return dispatchGesture(gesture, null, null);
    }

    private boolean swipe(float x1, float y1, float x2, float y2) {
        Path path = new Path();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 420)).build();
        return dispatchGesture(gesture, null, null);
    }

    private void sendResult(String message) {
        Intent result = new Intent(ACTION_RESULT);
        result.setPackage(getPackageName());
        result.putExtra(EXTRA_MESSAGE, message);
        sendBroadcast(result);
    }
}
