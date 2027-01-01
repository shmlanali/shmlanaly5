package com.shmlan.agent;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.text.TextUtils;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQUEST_SPEECH = 4102;
    private final int bg = Color.rgb(9, 13, 19);
    private final int panel = Color.rgb(19, 27, 37);
    private final int mint = Color.rgb(114, 228, 194);
    private TextView statusView;
    private TextView logView;
    private EditText commandInput;
    private CheckBox screenShareConsent;
    private BroadcastReceiver resultReceiver;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        buildScreen();
        registerAgentReceiver();
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(26), dp(20), dp(28));
        page.setBackgroundColor(bg);
        scroll.addView(page);
        setContentView(scroll);

        TextView brand = text("AL ZAEEM", 13, mint, true);
        brand.setLetterSpacing(0.20f);
        page.addView(brand);

        TextView title = text("مساعد التحكم الذكي", 28, Color.WHITE, true);
        LinearLayout.LayoutParams titleLp = params(-1, -2);
        titleLp.topMargin = dp(6);
        page.addView(title, titleLp);

        TextView subtitle = text("نفّذ المهام على جهازك، لا تكتفِ بشرحها.", 14,
                Color.rgb(164, 178, 192), false);
        LinearLayout.LayoutParams subLp = params(-1, -2);
        subLp.topMargin = dp(5);
        page.addView(subtitle, subLp);

        TextView aiSetupTitle = text("تسجيل الدخول إلى Gemini", 17, Color.WHITE, true);
        LinearLayout.LayoutParams setupTitleLp = params(-1, -2);
        setupTitleLp.topMargin = dp(18);
        page.addView(aiSetupTitle, setupTitleLp);

        TextView aiSetupNote = text("استخدم حساب Google داخل تطبيق Gemini الرسمي. لا تحتاج إلى مفتاح API. سجّل الدخول مرة واحدة في Gemini، ثم ارجع إلى AL ZAEEM.", 12,
                Color.rgb(155, 171, 185), false);
        LinearLayout.LayoutParams setupNoteLp = params(-1, -2);
        setupNoteLp.topMargin = dp(6);
        page.addView(aiSetupNote, setupNoteLp);

        Button openGemini = button("فتح Gemini وتسجيل الدخول", true);
        LinearLayout.LayoutParams openGeminiLp = params(-1, dp(46));
        openGeminiLp.topMargin = dp(10);
        page.addView(openGemini, openGeminiLp);
        openGemini.setOnClickListener(v -> openGeminiApp());

        screenShareConsent = new CheckBox(this);
        screenShareConsent.setText("أوافق على إرسال وصف الشاشة ومهمة التنفيذ إلى محادثة Gemini.");
        screenShareConsent.setTextColor(Color.rgb(202, 214, 224));
        screenShareConsent.setTextSize(12);
        screenShareConsent.setButtonTintList(android.content.res.ColorStateList.valueOf(mint));
        screenShareConsent.setChecked(getSharedPreferences("al_zaeem_secure_settings", MODE_PRIVATE)
                .getBoolean("screen_share_consent", false));
        LinearLayout.LayoutParams consentLp = params(-1, -2);
        consentLp.topMargin = dp(5);
        page.addView(screenShareConsent, consentLp);
        screenShareConsent.setOnCheckedChangeListener((buttonView, checked) ->
                getSharedPreferences("al_zaeem_secure_settings", MODE_PRIVATE)
                        .edit().putBoolean("screen_share_consent", checked).apply());

        LinearLayout statusCard = card();
        LinearLayout.LayoutParams cardLp = params(-1, -2);
        cardLp.topMargin = dp(22);
        page.addView(statusCard, cardLp);

        TextView statusTitle = text("حالة التحكم", 15, Color.WHITE, true);
        statusCard.addView(statusTitle);
        statusView = text("جارٍ فحص خدمة التحكم...", 13, Color.LTGRAY, false);
        LinearLayout.LayoutParams statusLp = params(-1, -2);
        statusLp.topMargin = dp(8);
        statusCard.addView(statusView, statusLp);

        Button enable = button("تفعيل التحكم عبر Accessibility", true);
        LinearLayout.LayoutParams enableLp = params(-1, dp(48));
        enableLp.topMargin = dp(14);
        statusCard.addView(enable, enableLp);
        enable.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } catch (Exception e) {
                Toast.makeText(this, "تعذر فتح إعدادات تسهيل الاستخدام", Toast.LENGTH_LONG).show();
            }
        });

        TextView commandTitle = text("ماذا تريد من الوكيل؟", 17, Color.WHITE, true);
        LinearLayout.LayoutParams commandTitleLp = params(-1, -2);
        commandTitleLp.topMargin = dp(24);
        page.addView(commandTitle, commandTitleLp);

        commandInput = new EditText(this);
        commandInput.setTextColor(Color.WHITE);
        commandInput.setHintTextColor(Color.rgb(127, 143, 158));
        commandInput.setHint("مثال: افتح YouTube وابحث عن ...");
        commandInput.setTextSize(15);
        commandInput.setSingleLine(false);
        commandInput.setMinLines(2);
        commandInput.setMaxLines(4);
        commandInput.setPadding(dp(15), dp(12), dp(15), dp(12));
        commandInput.setBackground(round(panel, 16, Color.rgb(43, 57, 71), 1));
        LinearLayout.LayoutParams inputLp = params(-1, -2);
        inputLp.topMargin = dp(10);
        page.addView(commandInput, inputLp);

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionLp = params(-1, dp(48));
        actionLp.topMargin = dp(10);
        page.addView(actionRow, actionLp);

        Button send = button("تنفيذ سريع", true);
        actionRow.addView(send, new LinearLayout.LayoutParams(0, -1, 1));
        send.setOnClickListener(v -> submitCommand());

        Button voice = button("صوت", false);
        LinearLayout.LayoutParams voiceLp = new LinearLayout.LayoutParams(dp(86), -1);
        voiceLp.leftMargin = dp(8);
        actionRow.addView(voice, voiceLp);
        voice.setOnClickListener(v -> startVoiceInput());

        LinearLayout smartRow = new LinearLayout(this);
        smartRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams smartRowLp = params(-1, dp(50));
        smartRowLp.topMargin = dp(9);
        page.addView(smartRow, smartRowLp);

        Button smartRun = button("تنفيذ ذكي • تلقائي", true);
        smartRow.addView(smartRun, new LinearLayout.LayoutParams(0, -1, 1));
        smartRun.setOnClickListener(v -> submitGeminiTask());

        Button stop = button("إيقاف", false);
        LinearLayout.LayoutParams stopLp = new LinearLayout.LayoutParams(dp(88), -1);
        stopLp.leftMargin = dp(8);
        smartRow.addView(stop, stopLp);
        stop.setOnClickListener(v -> stopCurrentTask());

        TextView agentNote = text(
                "Gemini API يحلل نص الشاشة ولقطتها، وAL ZAEEM ينفذ إجراءً واحداً ثم يتحقق من النتيجة ويكمل.",
                12, Color.rgb(132, 148, 164), false);
        LinearLayout.LayoutParams agentNoteLp = params(-1, -2);
        agentNoteLp.topMargin = dp(8);
        page.addView(agentNote, agentNoteLp);

        TextView quickTitle = text("أوامر سريعة", 17, Color.WHITE, true);
        LinearLayout.LayoutParams quickTitleLp = params(-1, -2);
        quickTitleLp.topMargin = dp(24);
        page.addView(quickTitle, quickTitleLp);

        addQuickButtons(page);

        TextView logTitle = text("سجل التنفيذ", 17, Color.WHITE, true);
        LinearLayout.LayoutParams logTitleLp = params(-1, -2);
        logTitleLp.topMargin = dp(24);
        page.addView(logTitle, logTitleLp);

        logView = text("لم يتم تنفيذ أي أمر بعد.", 13, Color.rgb(179, 192, 204), false);
        logView.setPadding(dp(14), dp(14), dp(14), dp(14));
        logView.setBackground(round(panel, 14, Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams logLp = params(-1, -2);
        logLp.topMargin = dp(9);
        page.addView(logView, logLp);

        TextView safety = text(
                "المهام العادية تعمل تلقائياً. الإرسال والحذف والدفع والنشر ومشاركة البيانات تتوقف لطلب موافقتك. أذونات Android وكلمات المرور والبصمة تظل بيدك.",
                12, Color.rgb(132, 148, 164), false);
        LinearLayout.LayoutParams safetyLp = params(-1, -2);
        safetyLp.topMargin = dp(18);
        page.addView(safety, safetyLp);
    }


    private void openGeminiApp() {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.bard");
            if (launch == null) {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.bard")));
                return;
            }
            startActivity(launch);
        } catch (Exception e) {
            Toast.makeText(this, "تعذر فتح Gemini. ثبّت التطبيق الرسمي أولاً.", Toast.LENGTH_LONG).show();
        }
    }

    private void addQuickButtons(LinearLayout page) {
        String[][] groups = {
                {"اقرأ الشاشة", "افتح YouTube", "افتح WhatsApp"},
                {"افتح Gmail", "مرر للأسفل", "ارجع"}
        };
        for (String[] row : groups) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lineLp = params(-1, dp(42));
            lineLp.topMargin = dp(8);
            page.addView(line, lineLp);
            for (String command : row) {
                Button b = button(command, false);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
                if (line.getChildCount() > 0) p.leftMargin = dp(6);
                line.addView(b, p);
                b.setOnClickListener(v -> dispatchCommand(command));
            }
        }
    }

    private void submitCommand() {
        String command = commandInput.getText().toString().trim();
        if (command.isEmpty()) {
            Toast.makeText(this, "اكتب أمراً أولاً", Toast.LENGTH_SHORT).show();
            return;
        }
        dispatchCommand(command);
        commandInput.setText("");
        View view = getCurrentFocus();
        if (view != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    private void submitGeminiTask() {
        String task = commandInput.getText().toString().trim();
        if (!getSharedPreferences("al_zaeem_secure_settings", MODE_PRIVATE)
                .getBoolean("screen_share_consent", false)) {
            appendLog("فعّل موافقة إرسال وصف الشاشة والمهمة إلى Gemini أولاً.");
            return;
        }
        if (task.isEmpty()) {
            Toast.makeText(this, "اكتب المهمة أولاً", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!isAccessibilityEnabled()) {
            appendLog("فعّل خدمة AL ZAEEM من إعدادات تسهيل الاستخدام أولاً.");
            return;
        }
        Intent intent = new Intent(DeviceAgentService.ACTION_START_GEMINI_TASK);
        intent.setPackage(getPackageName());
        intent.putExtra(DeviceAgentService.EXTRA_TASK, task);
        sendBroadcast(intent);
        appendLog("بدأت المهمة عبر جلسة Gemini المسجّل فيها حسابك: " + task);
        commandInput.setText("");
        hideKeyboard();
    }

    private void stopCurrentTask() {
        Intent intent = new Intent(DeviceAgentService.ACTION_STOP_TASK);
        intent.setPackage(getPackageName());
        sendBroadcast(intent);
        appendLog("أُرسل طلب إيقاف المهمة.");
    }

    private void hideKeyboard() {
        View view = getCurrentFocus();
        if (view != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    private void dispatchCommand(String command) {
        if (!isAccessibilityEnabled()) {
            appendLog("فعّل خدمة التحكم أولاً من الزر أعلى الصفحة.");
            return;
        }
        Intent intent = new Intent(DeviceAgentService.ACTION_COMMAND);
        intent.setPackage(getPackageName());
        intent.putExtra(DeviceAgentService.EXTRA_COMMAND, command);
        sendBroadcast(intent);
        appendLog("أُرسل إلى الوكيل: " + command);
    }

    private void registerAgentReceiver() {
        resultReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String message = intent.getStringExtra(DeviceAgentService.EXTRA_MESSAGE);
                if (message != null) appendLog(message);
                refreshStatus();
            }
        };
        IntentFilter filter = new IntentFilter(DeviceAgentService.ACTION_RESULT);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(resultReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(resultReceiver, filter);
        }
    }

    private boolean isAccessibilityEnabled() {
        String enabled = Settings.Secure.getString(
                getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        ComponentName component = new ComponentName(this, DeviceAgentService.class);
        TextUtils.SimpleStringSplitter splitter = new TextUtils.SimpleStringSplitter(':');
        splitter.setString(enabled);
        for (String item : splitter) {
            if (component.flattenToString().equalsIgnoreCase(item)) return true;
        }
        return false;
    }

    private void refreshStatus() {
        if (statusView == null) return;
        boolean enabled = isAccessibilityEnabled();
        boolean consent = getSharedPreferences("al_zaeem_secure_settings", MODE_PRIVATE)
                .getBoolean("screen_share_consent", false);
        statusView.setText("التحكم " + (enabled ? "مفعّل" : "غير مفعّل")
                + " • موافقة Gemini " + (consent ? "مفعّلة" : "مطلوبة")
                + " • سجّل الدخول داخل تطبيق Gemini.");
        statusView.setTextColor(enabled && consent ? mint : Color.rgb(255, 194, 110));
    }

    private void startVoiceInput() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar");
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "قل الأمر الذي تريد تنفيذه");
        try {
            startActivityForResult(intent, REQUEST_SPEECH);
        } catch (Exception e) {
            Toast.makeText(this, "خدمة الإدخال الصوتي غير متاحة على هذا الجهاز", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SPEECH && resultCode == RESULT_OK && data != null) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) {
                commandInput.setText(results.get(0));
                submitGeminiTask();
            }
        }
    }

    private void appendLog(String message) {
        if (logView == null) return;
        String old = logView.getText().toString();
        if ("لم يتم تنفيذ أي أمر بعد.".equals(old)) old = "";
        String updated = (old.isEmpty() ? "" : old + "\n\n") + message;
        if (updated.length() > 2200) updated = updated.substring(updated.length() - 2200);
        logView.setText(updated);
    }

    private LinearLayout card() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(16), dp(16), dp(16), dp(16));
        layout.setBackground(round(panel, 18, Color.rgb(37, 52, 66), 1));
        return layout;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(13);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setTextColor(primary ? bg : Color.WHITE);
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setBackground(round(primary ? mint : Color.rgb(29, 41, 54), 13,
                primary ? mint : Color.rgb(58, 75, 91), primary ? 0 : 1));
        return b;
    }

    private GradientDrawable round(int color, int radius, int strokeColor, int strokeWidth) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (strokeWidth > 0) drawable.setStroke(dp(strokeWidth), strokeColor);
        return drawable;
    }

    private LinearLayout.LayoutParams params(int width, int height) {
        return new LinearLayout.LayoutParams(width, height);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onDestroy() {
        if (resultReceiver != null) {
            try { unregisterReceiver(resultReceiver); } catch (Exception ignored) { }
        }
        super.onDestroy();
    }
}
