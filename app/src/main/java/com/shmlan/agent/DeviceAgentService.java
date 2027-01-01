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
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.inputmethod.InputMethodManager;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DeviceAgentService extends AccessibilityService {
    public static final String ACTION_COMMAND = "com.shmlan.agent.COMMAND";
    public static final String ACTION_START_GEMINI_TASK = "com.shmlan.agent.START_GEMINI_TASK";
    public static final String ACTION_STOP_TASK = "com.shmlan.agent.STOP_TASK";
    public static final String ACTION_RESULT = "com.shmlan.agent.RESULT";
    public static final String EXTRA_COMMAND = "command";
    public static final String EXTRA_TASK = "task";
    public static final String EXTRA_MESSAGE = "message";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private BroadcastReceiver commandReceiver;
    private WindowManager windowManager;
    private View approvalOverlay;
    private View floatingOverlay;
    private WindowManager.LayoutParams floatingParams;
    private EditText floatingTaskInput;
    private boolean floatingExpanded = false;
    private String pendingCommand;
    private JSONObject pendingAgentAction;
    private boolean receiverRegistered = false;

    // Gemini consumer-app bridge: experimental Accessibility UI automation, not a public API.
    private boolean geminiTaskActive = false;
    private boolean geminiAwaitingReply = false;
    private String activeGeminiTask = "";
    private String lastAgentPayload = "";
    private int geminiActionCount = 0;
    private int geminiWaitAttempts = 0;
    private Runnable geminiInspection;
    private Runnable geminiContinuation;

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

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(dp(10), dp(8), dp(10), dp(10));
        shell.setBackground(background(Color.rgb(10, 18, 27), 22, Color.rgb(91, 205, 178), 2));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);
        shell.addView(header, new LinearLayout.LayoutParams(-1, dp(42)));

        TextView brand = new TextView(this);
        brand.setText("SHAMLAN  •  AGENT");
        brand.setTextColor(Color.rgb(130, 235, 207));
        brand.setTextSize(12);
        brand.setTypeface(null, 1);
        header.addView(brand, new LinearLayout.LayoutParams(0, -1, 1));

        TextView status = new TextView(this);
        status.setText("● جاهز");
        status.setTextColor(Color.rgb(165, 185, 198));
        status.setTextSize(10);
        header.addView(status);

        Button toggle = new Button(this);
        toggle.setText("＋");
        toggle.setTextSize(17);
        toggle.setAllCaps(false);
        toggle.setTextColor(Color.WHITE);
        toggle.setBackground(background(Color.rgb(32, 49, 63), 14, Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams toggleLp = new LinearLayout.LayoutParams(dp(42), dp(38));
        toggleLp.leftMargin = dp(8);
        header.addView(toggle, toggleLp);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(View.GONE);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(-1, -2);
        bodyLp.topMargin = dp(7);
        shell.addView(body, bodyLp);

        floatingTaskInput = new EditText(this);
        floatingTaskInput.setTextColor(Color.WHITE);
        floatingTaskInput.setHintTextColor(Color.rgb(126, 146, 162));
        floatingTaskInput.setHint("اكتب المهمة التي تريد من SHAMLAN تنفيذها...");
        floatingTaskInput.setTextSize(14);
        floatingTaskInput.setMinLines(2);
        floatingTaskInput.setMaxLines(4);
        floatingTaskInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        floatingTaskInput.setBackground(background(Color.rgb(22, 34, 47), 14, Color.rgb(61, 83, 101), 1));
        body.addView(floatingTaskInput, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(-1, dp(42));
        actionsLp.topMargin = dp(8);
        body.addView(actions, actionsLp);

        Button intelligent = new Button(this);
        intelligent.setText("Gemini");
        intelligent.setAllCaps(false);
        intelligent.setTextSize(12);
        intelligent.setTextColor(Color.rgb(7, 20, 22));
        intelligent.setBackground(background(Color.rgb(105, 226, 190), 13, Color.TRANSPARENT, 0));
        actions.addView(intelligent, new LinearLayout.LayoutParams(0, -1, 1));
        intelligent.setOnClickListener(v -> {
            String task = floatingTaskInput.getText().toString().trim();
            if (task.isEmpty()) {
                sendResult("اكتب المهمة أولاً في اللوحة العائمة.");
                return;
            }
            floatingTaskInput.setText("");
            startGeminiTask(task);
            setFloatingExpanded(false);
        });

        Button local = new Button(this);
        local.setText("محلي");
        local.setAllCaps(false);
        local.setTextSize(12);
        local.setTextColor(Color.WHITE);
        local.setBackground(background(Color.rgb(39, 57, 73), 13, Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams localLp = new LinearLayout.LayoutParams(0, -1, 1);
        localLp.leftMargin = dp(6);
        actions.addView(local, localLp);
        local.setOnClickListener(v -> {
            String command = floatingTaskInput.getText().toString().trim();
            if (!command.isEmpty()) {
                floatingTaskInput.setText("");
                handleCommand(command);
                setFloatingExpanded(false);
            }
        });

        Button stop = new Button(this);
        stop.setText("إيقاف");
        stop.setAllCaps(false);
        stop.setTextSize(11);
        stop.setTextColor(Color.WHITE);
        stop.setBackground(background(Color.rgb(105, 43, 53), 13, Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams stopLp = new LinearLayout.LayoutParams(dp(70), -1);
        stopLp.leftMargin = dp(6);
        actions.addView(stop, stopLp);
        stop.setOnClickListener(v -> stopAgentTask("أوقفت المهمة بطلب منك."));

        toggle.setOnClickListener(v -> setFloatingExpanded(!floatingExpanded));
        header.setOnClickListener(v -> setFloatingExpanded(!floatingExpanded));

        floatingParams = new WindowManager.LayoutParams(
                getResources().getDisplayMetrics().widthPixels - dp(24),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        floatingParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        floatingParams.y = dp(74);
        try {
            windowManager.addView(shell, floatingParams);
            floatingOverlay = shell;
            sendResult("اللوحة العائمة SHAMLAN جاهزة. اضغط ＋ لكتابة مهمة من أي تطبيق.");
        } catch (Exception e) {
            sendResult("تعذر إظهار اللوحة العائمة على هذا الجهاز.");
        }
    }

    private void setFloatingExpanded(boolean expanded) {
        if (floatingOverlay == null || floatingParams == null || floatingTaskInput == null) return;
        floatingExpanded = expanded;
        LinearLayout shell = (LinearLayout) floatingOverlay;
        if (shell.getChildCount() < 2) return;
        View body = shell.getChildAt(1);
        Button toggle = (Button) ((LinearLayout) shell.getChildAt(0)).getChildAt(2);
        body.setVisibility(expanded ? View.VISIBLE : View.GONE);
        toggle.setText(expanded ? "−" : "＋");
        if (expanded) {
            floatingParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        } else {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(floatingTaskInput.getWindowToken(), 0);
            floatingParams.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            floatingTaskInput.clearFocus();
        }
        try {
            windowManager.updateViewLayout(floatingOverlay, floatingParams);
            if (expanded) {
                floatingTaskInput.requestFocus();
                floatingTaskInput.postDelayed(() -> {
                    InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(floatingTaskInput, InputMethodManager.SHOW_IMPLICIT);
                }, 180);
            }
        } catch (Exception ignored) { }
    }

    private void removeFloatingLauncher() {
        if (floatingOverlay != null && windowManager != null) {
            try { windowManager.removeView(floatingOverlay); } catch (Exception ignored) { }
            floatingOverlay = null;
            floatingTaskInput = null;
            floatingParams = null;
        }
    }

    private void registerCommandReceiver() {
        if (receiverRegistered) return;
        commandReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                if (ACTION_STOP_TASK.equals(intent.getAction())) {
                    stopAgentTask("أوقفت المهمة بطلب منك.");
                    return;
                }
                if (ACTION_START_GEMINI_TASK.equals(intent.getAction())) {
                    String task = intent.getStringExtra(EXTRA_TASK);
                    if (task != null && !task.trim().isEmpty()) startGeminiTask(task.trim());
                    return;
                }
                if (!ACTION_COMMAND.equals(intent.getAction())) return;
                String command = intent.getStringExtra(EXTRA_COMMAND);
                if (command != null && !command.trim().isEmpty()) handleCommand(command.trim());
            }
        };
        IntentFilter filter = new IntentFilter(ACTION_COMMAND);
        filter.addAction(ACTION_START_GEMINI_TASK);
        filter.addAction(ACTION_STOP_TASK);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(commandReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(commandReceiver, filter);
        }
        receiverRegistered = true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!geminiTaskActive || !geminiAwaitingReply || event == null) return;
        CharSequence packageName = event.getPackageName();
        if (packageName != null && "com.google.android.apps.bard".contentEquals(packageName)) {
            scheduleGeminiInspection();
        }
    }

    @Override
    public void onInterrupt() {
        stopAgentTask("تم إيقاف تفاعل خدمة التحكم مؤقتاً بواسطة النظام.");
    }

    @Override
    public void onDestroy() {
        stopAgentTask(null);
        removeApprovalOverlay();
        removeFloatingLauncher();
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
                if (pendingAgentAction != null) {
                    JSONObject approvedAction = pendingAgentAction;
                    pendingAgentAction = null;
                    executeGeminiAction(approvedAction);
                } else {
                    executeSequence(approvedCommand);
                }
            }
        });
        cancel.setOnClickListener(v -> {
            removeApprovalOverlay();
            pendingCommand = null;
            boolean wasAgentAction = pendingAgentAction != null;
            pendingAgentAction = null;
            sendResult("ألغيت المهمة الحساسة. لم يتم تنفيذها.");
            if (wasAgentAction) stopAgentTask("أوقفت Gemini المهمة بعد رفض الإجراء الحساس.");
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

    // Starts a user-authorized multi-step task using the installed Gemini Android app.
    private void startGeminiTask(String task) {
        if (!geminiTaskActive && getRootInActiveWindow() == null && windowManager == null) {
            sendResult("خدمة الوصول غير جاهزة. فعّل SHAMLAN من إعدادات تسهيل الاستخدام.");
            return;
        }
        if (task == null || task.trim().isEmpty()) return;
        stopAgentTask(null);
        activeGeminiTask = task.trim();
        geminiTaskActive = true;
        geminiAwaitingReply = false;
        geminiActionCount = 0;
        geminiWaitAttempts = 0;
        lastAgentPayload = "";
        if (!launchGeminiApp()) {
            fallbackToLocal(task, "تعذر فتح Gemini؛ انتقلت إلى الوضع المحلي للأوامر الأساسية.");
            return;
        }
        sendResult("بدأت المهمة. Gemini يخطط، وSHAMLAN ينفّذ ويتحقق من الشاشة بعد كل خطوة.");
        handler.postDelayed(() -> sendGeminiMessage(buildInitialGeminiPrompt()), 2300);
    }

    // Local fallback is deliberately limited to the built-in allowlisted Arabic commands.
    // It is not a local language model and must not claim general AI capability.
    private void fallbackToLocal(String task, String reason) {
        if (task == null || task.trim().isEmpty()) {
            stopAgentTask(reason);
            return;
        }
        stopAgentTask(null);
        sendResult(reason + " يدعم الوضع المحلي أوامر الهاتف الأساسية فقط.");
        handleCommand(task.trim());
    }

    private void stopAgentTask(String message) {
        geminiTaskActive = false;
        geminiAwaitingReply = false;
        activeGeminiTask = "";
        pendingAgentAction = null;
        if (geminiInspection != null) handler.removeCallbacks(geminiInspection);
        if (geminiContinuation != null) handler.removeCallbacks(geminiContinuation);
        geminiInspection = null;
        geminiContinuation = null;
        removeApprovalOverlay();
        pendingCommand = null;
        if (message != null && !message.trim().isEmpty()) sendResult(message);
    }

    private boolean launchGeminiApp() {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.bard");
            if (launch == null) return false;
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private String buildInitialGeminiPrompt() {
        return "أنت محرك التخطيط لوكيل Android اسمه AL ZAEEM. المستخدم فوّض هذه المهمة: " + activeGeminiTask
                + "\nحلّل الشاشة الحالية وحدد خطوة واحدة فقط في كل رد. لا تدّعِ تنفيذ شيء لم تنفذه SHAMLAN. "
                + "أعد النتيجة كسطر واحد يبدأ حرفياً SHAMLAN_RESULT: ثم كائن JSON صالح فقط. "
                + "الحقول: type (action أو done أو ask_user)، action، target، text، requires_confirmation، reason، summary. "
                + "الأفعال المسموحة فقط: open_app, open_url, tap_text, type_text, scroll_down, scroll_up, back, home, read_screen, wait. "
                + "لا تكتب Java أو Shell أو أوامر نظام أو تعليمات قابلة للتنفيذ خارج هذه القائمة. "
                + "أرسل إجراء واحداً في كل مرة وانتظر تقرير SHAMLAN قبل الخطوة التالية. "
                + "اجعل requires_confirmation=true قبل النشر أو الحذف أو الشراء أو الدفع أو الإرسال أو مشاركة أي بيانات. "
                + "لا تطلب كلمات مرور أو رموز تحقق أو بصمات؛ اطلب من المستخدم إدخالها بنفسه. "
                + "عند اكتمال المهمة أعد type=done وملخصاً صادقاً. إذا احتجت قراراً بشرياً أعد type=ask_user.";
    }

    private void sendGeminiMessage(String message) {
        if (!geminiTaskActive) return;
        if (!isGeminiWindow()) {
            if (!launchGeminiApp()) {
                if (geminiActionCount == 0) {
                    fallbackToLocal(activeGeminiTask, "تعذر الوصول إلى Gemini قبل تنفيذ أي خطوة؛ انتقلت إلى الوضع المحلي.");
                } else {
                    stopAgentTask("فُقد الاتصال بـ Gemini بعد بدء التنفيذ. أوقفت المهمة لتجنب تكرار الخطوات.");
                }
                return;
            }
            handler.postDelayed(() -> writeGeminiMessage(message, 0), 1700);
        } else {
            writeGeminiMessage(message, 0);
        }
    }

    private boolean isGeminiWindow() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null) return false;
        return "com.google.android.apps.bard".contentEquals(root.getPackageName());
    }

    private void writeGeminiMessage(String message, int attempt) {
        if (!geminiTaskActive) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null
                || !"com.google.android.apps.bard".contentEquals(root.getPackageName())) {
            if (attempt < 3) {
                handler.postDelayed(() -> writeGeminiMessage(message, attempt + 1), 1200);
            } else {
                if (geminiActionCount == 0) {
                    fallbackToLocal(activeGeminiTask, "لم أتمكن من الوصول إلى محادثة Gemini؛ انتقلت إلى الوضع المحلي.");
                } else {
                    stopAgentTask("تعذر الوصول إلى Gemini بعد بدء المهمة. أوقفت التنفيذ لتجنب تكرار الخطوات.");
                }
            }
            return;
        }

        String geminiPageText = normalize(collectScreenText(root));
        if (containsAny(geminiPageText, "تسجيل الدخول", "sign in", "log in",
                "choose an account", "اختيار حساب", "continue with google",
                "تسجيل الدخول باستخدام google")) {
            sendResult("افتح حسابك في تطبيق Gemini وسجّل الدخول يدوياً، ثم أعد بدء المهمة. لن أدخل بيانات الحساب نيابةً عنك.");
            geminiAwaitingReply = false;
            return;
        }

        AccessibilityNodeInfo field = findEditable(root, true);
        if (field == null) field = findEditable(root, false);
        if (field == null) {
            if (attempt < 2) {
                handler.postDelayed(() -> writeGeminiMessage(message, attempt + 1), 1100);
            } else {
                sendResult("لم أجد حقل الكتابة في Gemini. المس مربع الرسالة في Gemini ثم أعد تشغيل المهمة من لوحة SHAMLAN.");
                geminiAwaitingReply = false;
            }
            return;
        }

        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, message);
        boolean inserted = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        if (!inserted) {
            sendResult("رفضت واجهة Gemini إدخال الرسالة آلياً. لم أتابع التنفيذ؛ أدخل الرسالة يدوياً أو أعد المحاولة.");
            geminiAwaitingReply = false;
            return;
        }

        handler.postDelayed(() -> {
            AccessibilityNodeInfo currentRoot = getRootInActiveWindow();
            boolean sent = currentRoot != null && clickGeminiSendButton(currentRoot);
            if (!sent) {
                AccessibilityNodeInfo currentField = findEditable(currentRoot, true);
                if (currentField == null) currentField = findEditable(currentRoot, false);
                if (currentField != null && Build.VERSION.SDK_INT >= 30) {
                    sent = currentField.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
                }
            }
            if (!sent) {
                sendResult("كتبت الرسالة في Gemini لكن لم أتمكن من إرسالها. اضغط زر الإرسال في Gemini ثم انتظر.");
                geminiAwaitingReply = false;
                return;
            }
            geminiAwaitingReply = true;
            geminiWaitAttempts = 0;
            scheduleGeminiInspection();
            sendResult("أُرسلت خطوة التخطيط إلى Gemini. أنتظر رداً منظماً...");
        }, 450);
    }

    private boolean clickGeminiSendButton(AccessibilityNodeInfo node) {
        if (node == null) return false;
        CharSequence t = node.getText();
        CharSequence d = node.getContentDescription();
        String label = normalize((t == null ? "" : t.toString()) + " " + (d == null ? "" : d.toString()));
        boolean sendLabel = label.equals("send") || label.equals("ارسال")
                || label.contains("send message") || label.contains("ارسال الرساله")
                || label.contains("send prompt");
        if (node.isClickable() && sendLabel) return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        for (int i = 0; i < node.getChildCount(); i++) {
            if (clickGeminiSendButton(node.getChild(i))) return true;
        }
        return false;
    }

    private void scheduleGeminiInspection() {
        if (!geminiTaskActive || !geminiAwaitingReply) return;
        if (geminiInspection != null) handler.removeCallbacks(geminiInspection);
        geminiInspection = this::inspectGeminiReply;
        handler.postDelayed(geminiInspection, 2300);
    }

    private void inspectGeminiReply() {
        if (!geminiTaskActive || !geminiAwaitingReply) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null
                || !"com.google.android.apps.bard".contentEquals(root.getPackageName())) {
            geminiWaitAttempts++;
            if (geminiWaitAttempts > 15) {
                stopAgentTask("لم يصل رد قابل للقراءة من Gemini. أوقفت المهمة بأمان.");
            } else {
                handler.postDelayed(() -> inspectGeminiReply(), 1800);
            }
            return;
        }
        if (isGeminiGenerating(root)) {
            geminiWaitAttempts++;
            if (geminiWaitAttempts > 22) {
                stopAgentTask("استغرق Gemini وقتاً طويلاً في توليد الرد. أوقفت المهمة بأمان.");
            } else {
                handler.postDelayed(() -> inspectGeminiReply(), 1800);
            }
            return;
        }

        String screen = collectScreenText(root);
        String payload = extractAgentPayload(screen);
        if (payload.isEmpty() || payload.equals(lastAgentPayload)) {
            geminiWaitAttempts++;
            if (geminiWaitAttempts > 12) {
                stopAgentTask("لم أتمكن من قراءة رد SHAMLAN_RESULT من Gemini. لم أنفذ أي إجراء غير متحقق.");
            } else {
                handler.postDelayed(() -> inspectGeminiReply(), 1800);
            }
            return;
        }

        try {
            JSONObject response = new JSONObject(payload);
            lastAgentPayload = payload;
            geminiAwaitingReply = false;
            handleGeminiResponse(response);
        } catch (Exception e) {
            stopAgentTask("وصل رد من Gemini لكنه ليس JSON صالحاً. أوقفت التنفيذ بدلاً من تخمين الإجراء.");
        }
    }

    private boolean isGeminiGenerating(AccessibilityNodeInfo node) {
        if (node == null) return false;
        CharSequence t = node.getText();
        CharSequence d = node.getContentDescription();
        String label = normalize((t == null ? "" : t.toString()) + " " + (d == null ? "" : d.toString()));
        if (label.contains("stop generating") || label.contains("stop response")
                || label.contains("ايقاف التوليد") || label.contains("ايقاف الرد")) return true;
        for (int i = 0; i < node.getChildCount(); i++) {
            if (isGeminiGenerating(node.getChild(i))) return true;
        }
        return false;
    }

    private String collectScreenText(AccessibilityNodeInfo root) {
        StringBuilder out = new StringBuilder();
        collectLongText(root, out, 0);
        return out.toString();
    }

    private void collectLongText(AccessibilityNodeInfo node, StringBuilder out, int depth) {
        if (node == null || depth > 40 || out.length() > 14000) return;
        CharSequence t = node.getText();
        CharSequence d = node.getContentDescription();
        if (t != null && !t.toString().trim().isEmpty()) out.append(t.toString().trim()).append('\n');
        else if (d != null && !d.toString().trim().isEmpty()) out.append(d.toString().trim()).append('\n');
        for (int i = 0; i < node.getChildCount(); i++) collectLongText(node.getChild(i), out, depth + 1);
    }

    private String extractAgentPayload(String screen) {
        int marker = screen.lastIndexOf("SHAMLAN_RESULT:");
        if (marker < 0) return "";
        int start = screen.indexOf('{', marker);
        if (start < 0) return "";
        boolean inString = false;
        boolean escaped = false;
        int depth = 0;
        for (int i = start; i < screen.length(); i++) {
            char c = screen.charAt(i);
            if (inString) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') inString = false;
            } else {
                if (c == '"') inString = true;
                else if (c == '{') depth++;
                else if (c == '}' && --depth == 0) return screen.substring(start, i + 1).trim();
            }
        }
        return "";
    }

    private void handleGeminiResponse(JSONObject response) {
        String type = response.optString("type", "action");
        if ("done".equalsIgnoreCase(type)) {
            String summary = response.optString("summary", "أفاد Gemini بأن المهمة اكتملت.");
            stopAgentTask("اكتملت المهمة وفق تقرير Gemini: " + summary);
            return;
        }
        if ("ask_user".equalsIgnoreCase(type)) {
            String question = response.optString("summary", response.optString("reason", "تحتاج المهمة إلى تدخل منك."));
            stopAgentTask("تحتاج المهمة إلى قرار منك: " + question);
            return;
        }
        if (!"action".equalsIgnoreCase(type)) {
            stopAgentTask("نوع الرد غير معروف. أوقفت التنفيذ.");
            return;
        }
        if (++geminiActionCount > 30) {
            stopAgentTask("وصلت المهمة إلى حد 30 خطوة. أوقفتها لحمايتك من حلقة تنفيذ غير منتهية.");
            return;
        }

        String action = response.optString("action", "").trim().toLowerCase(Locale.ROOT);
        String target = response.optString("target", "").trim();
        String text = response.optString("text", "").trim();
        String reason = response.optString("reason", "");
        boolean confirmation = response.optBoolean("requires_confirmation", false);
        if (!isAllowedGeminiAction(action)) {
            stopAgentTask("طلب Gemini إجراءً غير مسموح: " + action);
            return;
        }
        String riskText = normalize(action + " " + target + " " + text);
        if (requiresManualSystemAction(riskText)) {
            stopAgentTask("تتطلب هذه الخطوة إدخال بيانات اعتماد أو تدخلاً نظامياً منك. لم أنفذها.");
            return;
        }
        if (confirmation || isHighImpact(riskText)) {
            pendingAgentAction = response;
            String detail = "Gemini يطلب: " + action + " — " + (target.isEmpty() ? text : target);
            if (!reason.isEmpty()) detail += "\nالسبب: " + reason;
            showApprovalOverlay(detail);
            return;
        }
        executeGeminiAction(response);
    }

    private boolean isAllowedGeminiAction(String action) {
        return "open_app".equals(action) || "open_url".equals(action)
                || "tap_text".equals(action) || "type_text".equals(action)
                || "scroll_down".equals(action) || "scroll_up".equals(action)
                || "back".equals(action) || "home".equals(action)
                || "read_screen".equals(action) || "wait".equals(action);
    }

    private void executeGeminiAction(JSONObject response) {
        if (!geminiTaskActive) return;
        String action = response.optString("action", "").trim().toLowerCase(Locale.ROOT);
        String target = response.optString("target", "").trim();
        String text = response.optString("text", "").trim();
        boolean success = false;
        String result;

        try {
            switch (action) {
                case "open_app":
                    success = openApp(target);
                    result = success ? "تم فتح التطبيق: " + target : "تعذر العثور على التطبيق: " + target;
                    break;
                case "open_url":
                    Uri uri = Uri.parse(target);
                    String scheme = uri.getScheme();
                    if (("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                            && uri.getHost() != null) {
                        Intent web = new Intent(Intent.ACTION_VIEW, uri);
                        web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(web);
                        success = true;
                    }
                    result = success ? "تم فتح الرابط المطلوب." : "رفضت رابطاً غير صالح أو غير آمن.";
                    break;
                case "tap_text":
                    success = clickByText(target);
                    result = success ? "تم الضغط على: " + target : "لم أعثر على العنصر: " + target;
                    break;
                case "type_text":
                    success = typeIntoFocusedField(text);
                    result = success ? "تم إدخال النص في الحقل النشط." : "لم أعثر على حقل إدخال نشط.";
                    break;
                case "scroll_down":
                    success = scrollScreen(true);
                    result = success ? "تم التمرير للأسفل." : "تعذر التمرير للأسفل.";
                    break;
                case "scroll_up":
                    success = scrollScreen(false);
                    result = success ? "تم التمرير للأعلى." : "تعذر التمرير للأعلى.";
                    break;
                case "back":
                    success = performGlobalAction(GLOBAL_ACTION_BACK);
                    result = success ? "تم الرجوع." : "تعذر الرجوع.";
                    break;
                case "home":
                    success = performGlobalAction(GLOBAL_ACTION_HOME);
                    result = success ? "تم فتح الشاشة الرئيسية." : "تعذر فتح الرئيسية.";
                    break;
                case "read_screen":
                    success = true;
                    result = "تمت قراءة الشاشة الحالية.";
                    break;
                case "wait":
                    success = true;
                    result = "انتظرت قبل متابعة المهمة.";
                    break;
                default:
                    result = "الإجراء غير مدعوم.";
            }
        } catch (Exception e) {
            result = "فشل الإجراء بسبب خطأ في واجهة Android: " + e.getClass().getSimpleName();
        }

        final String actionResult = result;
        final boolean actionSuccess = success;
        int delay = "wait".equals(action) ? 2500 : 1400;
        geminiContinuation = () -> {
            if (!geminiTaskActive) return;
            String snapshot = readActiveScreen();
            if (snapshot.length() > 5200) snapshot = snapshot.substring(0, 5200);
            String feedback = "نتيجة الخطوة " + geminiActionCount + ": "
                    + (actionSuccess ? "نجحت." : "لم تنجح.") + " " + actionResult
                    + "\nاسم الإجراء: " + action
                    + "\nالنص المرصود من الشاشة بعد الإجراء:\n" + snapshot
                    + "\nتابع المهمة بخطوة واحدة فقط أو أرسل done إذا اكتملت. أعد صيغة SHAMLAN_RESULT كما اتفقنا.";
            sendGeminiMessage(feedback);
        };
        handler.postDelayed(geminiContinuation, delay);
        sendResult("الخطوة " + geminiActionCount + ": " + actionResult);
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
