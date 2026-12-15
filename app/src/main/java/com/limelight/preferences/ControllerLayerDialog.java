package com.limelight.preferences;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.SwitchCompat;
import androidx.preference.Preference;

import com.limelight.R;
import com.limelight.binding.input.ControllerHandler;
import com.limelight.binding.input.ControllerLayer.Config;

import java.util.Map;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static com.limelight.binding.input.ControllerLayer.BUTTONS;
import static com.limelight.binding.input.ControllerLayer.KEYS;
import static com.limelight.binding.input.ControllerLayer.PHONE_DOWN;
import static com.limelight.binding.input.ControllerLayer.PHONE_UP;

final class ControllerLayerDialog extends Dialog {
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Config config;
    private final Preference preference;
    private final LinearLayout content;
    private final TextView title;
    private final Button back;
    private final ScrollView scroll;

    private ControllerHandler capture;
    private boolean choosingLayer;
    private int deviceId, held, detected;
    private TextView prompt;
    private boolean main;

    static void attach(Activity activity, SharedPreferences prefs, Preference preference) {
        updateSummary(activity, preference, Config.read(prefs));
        preference.setOnPreferenceClickListener(p -> {
            new ControllerLayerDialog(activity, prefs, p).show();
            return true;
        });
    }

    private static void updateSummary(Activity activity, Preference preference, Config config) {
        String summary = config.layer == 0 ? activity.getString(R.string.controller_layer_help)
                : activity.getResources().getQuantityString(R.plurals.layer_summary, config.bindings.size(),
                BUTTONS.get(config.layer), config.bindings.size(),
                activity.getString(config.active() ? R.string.layer_on : R.string.layer_off));
        if (!config.volumeBindings.isEmpty()) {
            String volume = activity.getString(R.string.phone_volume_summary,
                    volumeLabel(activity, config, PHONE_UP), volumeLabel(activity, config, PHONE_DOWN));
            summary = config.layer == 0 ? volume : summary + "\n" + volume;
        }
        preference.setSummary(summary);
    }

    private static String volumeLabel(Activity activity, Config config, int button) {
        Integer key = config.volumeBindings.get(button);
        return key == null ? activity.getString(R.string.phone_volume_default) : KEYS.get(key);
    }

    ControllerLayerDialog(Activity activity, SharedPreferences prefs, Preference preference) {
        super(activity, android.R.style.Theme_Material_Dialog_Alert);
        this.activity = activity;
        this.prefs = prefs;
        this.preference = preference;
        config = Config.read(prefs);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = column();
        root.setPadding(dp(16), dp(12), dp(16), dp(6));
        title = new TextView(getContext());
        title.setTextSize(20);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(dp(6), dp(6), dp(6), dp(10));
        root.addView(title);
        scroll = new ScrollView(getContext());
        content = column();
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));
        back = button("", v -> goBack());
        root.addView(back, MATCH_PARENT, WRAP_CONTENT);
        setContentView(root);
        showMain();
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private int dp(int value) {
        return Math.round(value * getContext().getResources().getDisplayMetrics().density);
    }

    private String label(int id, Object... args) {
        return activity.getString(id, args);
    }

    private TextView note(String message) {
        TextView text = new TextView(getContext());
        text.setText(message);
        text.setTextSize(15);
        text.setPadding(dp(6), dp(8), dp(6), dp(12));
        content.addView(text);
        return text;
    }

    private Button button(String text, View.OnClickListener listener) {
        Button button = new Button(getContext());
        button.setAllCaps(false);
        button.setText(text);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(4), dp(4), dp(4), dp(4));
        button.setMinHeight(dp(48));
        button.setOnClickListener(listener);
        return button;
    }

    private void action(String text, View.OnClickListener listener) {
        content.addView(button(text, listener), MATCH_PARENT, WRAP_CONTENT);
    }

    private void page(String heading, boolean main) {
        stopCapture();
        this.main = main;
        title.setText(heading);
        back.setText(main ? R.string.layer_done : android.R.string.cancel);
        content.removeAllViews();
        scroll.scrollTo(0, 0);
    }

    private void save() {
        config.save(prefs);
        updateSummary(activity, preference, config);
    }

    private String chord(int button) {
        return BUTTONS.get(config.layer) + " + " + BUTTONS.get(button);
    }

    private void showMain() {
        page(label(R.string.controller_layer_title), true);
        if (config.layer == 0) {
            note(label(R.string.layer_empty));
            action(label(R.string.layer_set), v -> listen(true));
        } else {
            showControllerBindings();
        }
        note(label(R.string.phone_volume_title)).setTypeface(null, Typeface.BOLD);
        showVolumeBinding(PHONE_UP, R.string.phone_volume_up);
        showVolumeBinding(PHONE_DOWN, R.string.phone_volume_down);
        note(label(R.string.phone_volume_help));
    }

    private void showVolumeBinding(int button, int nameId) {
        String name = label(nameId);
        action(label(R.string.phone_volume_binding, name, volumeLabel(activity, config, button)),
                v -> chooseKey(button, name, config.volumeBindings));
    }

    private void showControllerBindings() {
        if (!config.bindings.isEmpty()) {
            SwitchCompat enabled = new SwitchCompat(activity);
            enabled.setText(R.string.layer_enabled);
            enabled.setChecked(config.enabled);
            enabled.setMinHeight(dp(48));
            enabled.setPadding(dp(6), 0, dp(6), 0);
            enabled.setOnCheckedChangeListener((v, checked) -> {
                config.enabled = checked;
                save();
            });
            content.addView(enabled);
        }
        action(label(R.string.layer_change, BUTTONS.get(config.layer)), v -> listen(true));
        action(label(R.string.layer_add), v -> listen(false));
        for (Map.Entry<Integer, Integer> binding : config.bindings.entrySet()) {
            int button = binding.getKey();
            action(chord(button) + "  →  " + KEYS.get(binding.getValue()), v -> chooseKey(button));
        }
        note(label(R.string.layer_hint));
    }

    private void listen(boolean layer) {
        page(label(layer ? R.string.layer_set : R.string.layer_add), false);
        choosingLayer = layer;
        held = detected = 0;
        prompt = note(instructions());
        // Focus a non-actionable view before leaving touch mode. Otherwise Android
        // can use the first D-pad down to focus a button instead of delivering it.
        prompt.setFocusableInTouchMode(true);
        prompt.requestFocus();
        action(label(R.string.layer_pick), v -> chooseButton());
        capture = ControllerHandler.forCapture(activity, PreferenceConfiguration.readPreferences(activity, prefs),
                this::onButtons);
    }

    private String instructions() {
        return choosingLayer ? label(R.string.layer_press) : label(R.string.layer_hold, BUTTONS.get(config.layer));
    }

    private void onButtons(int device, int buttons) {
        if (held != 0 && device != deviceId) return;
        deviceId = device;
        int pressed = buttons & ~held;
        held = buttons;
        if (detected != 0) {
            if (buttons == 0) selected(detected);
            return;
        }
        if (!choosingLayer) {
            if ((buttons & config.layer) == 0) {
                prompt.setText(instructions());
                return;
            }
            prompt.setText(label(R.string.layer_ready, BUTTONS.get(config.layer)));
            pressed &= ~config.layer;
        }
        if (BUTTONS.containsKey(pressed)) {
            detected = pressed;
            prompt.setText(label(R.string.layer_release, BUTTONS.get(pressed)));
        }
    }

    private void chooseButton() {
        page(label(choosingLayer ? R.string.layer_set : R.string.layer_add), false);
        for (Map.Entry<Integer, String> item : BUTTONS.entrySet()) {
            int button = item.getKey();
            if (!choosingLayer && config.layer == button) continue;
            action(item.getValue(), v -> selected(button));
        }
    }

    private void selected(int button) {
        if (!choosingLayer) {
            chooseKey(button);
        } else {
            if (config.bindings.containsKey(button)) {
                Toast.makeText(activity, R.string.layer_conflict, Toast.LENGTH_LONG).show();
            } else {
                config.layer = button;
                save();
            }
            showMain();
        }
    }

    private void chooseKey(int button) {
        chooseKey(button, chord(button), config.bindings);
    }

    private void chooseKey(int button, String name, Map<Integer, Integer> bindings) {
        page(label(R.string.layer_key, name), false);
        if (bindings.containsKey(button)) {
            note(label(R.string.layer_current, KEYS.get(bindings.get(button))));
            action(label(R.string.layer_remove), v -> {
                bindings.remove(button);
                if (bindings == config.bindings && bindings.isEmpty()) config.enabled = true;
                save();
                showMain();
            });
        }
        LinearLayout row = null;
        int columns = 5, used = 0;
        for (Map.Entry<Integer, String> key : KEYS.entrySet()) {
            int code = key.getKey();
            int group = 0;
            switch (code) {
                case 'A': group = R.string.layer_letters; columns = 5; break;
                case '0': group = R.string.layer_numbers; columns = 5; break;
                case 32: group = R.string.layer_controls; columns = 3; break;
                case 37: group = R.string.layer_navigation; columns = 3; break;
                case 112: group = R.string.layer_functions; columns = 4; break;
                case 192: group = R.string.layer_punctuation; columns = 4; break;
                case 144: group = R.string.layer_numpad; columns = 3; break;
                case 173: group = R.string.layer_media; columns = 3; break;
            }
            if (group != 0) {
                note(label(group)).setTypeface(null, Typeface.BOLD);
                row = null;
            }
            if (row == null || used == columns) {
                row = new LinearLayout(getContext());
                row.setWeightSum(columns);
                content.addView(row, MATCH_PARENT, WRAP_CONTENT);
                used = 0;
            }
            Button choice = button(key.getValue(), v -> {
                bindings.put(button, code);
                save();
                showMain();
            });
            row.addView(choice, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
            used++;
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (capture != null && (event.isFromSource(InputDevice.SOURCE_GAMEPAD)
                || event.isFromSource(InputDevice.SOURCE_DPAD) || KeyEvent.isGamepadButton(event.getKeyCode())
                || event.isFromSource(InputDevice.SOURCE_JOYSTICK))) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) capture.handleButtonDown(event);
            else if (event.getAction() == KeyEvent.ACTION_UP) capture.handleButtonUp(event);
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (capture != null && event.isFromSource(InputDevice.SOURCE_CLASS_JOYSTICK)) {
            capture.handleMotionEvent(event);
            return true;
        }
        return super.dispatchGenericMotionEvent(event);
    }

    private void stopCapture() {
        if (capture != null) {
            capture.destroy();
            capture = null;
        }
    }

    private void goBack() {
        if (main) dismiss();
        else showMain();
    }

    @Override public void onBackPressed() {
        goBack();
    }

    @Override protected void onStop() {
        stopCapture();
        super.onStop();
    }
}
