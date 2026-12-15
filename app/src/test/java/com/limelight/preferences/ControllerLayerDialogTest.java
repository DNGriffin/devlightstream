package com.limelight.preferences;

import android.app.Application;
import android.app.Dialog;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.Preference;
import androidx.preference.PreferenceManager;

import com.limelight.R;
import com.limelight.binding.input.ControllerLayer;
import com.limelight.shadows.ShadowMoonBridge;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static com.limelight.nvstream.input.ControllerPacket.*;
import static org.junit.Assert.*;

@Config(sdk = 33, application = Application.class, shadows = ShadowMoonBridge.class)
@RunWith(RobolectricTestRunner.class)
public class ControllerLayerDialogTest {
    private View find(View view, String label) {
        if (view instanceof TextView && ((TextView) view).getText().toString().equals(label)) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), label);
                if (result != null) return result;
            }
        }
        return null;
    }

    private void tap(Dialog dialog, String label) {
        View v = find(dialog.getWindow().getDecorView(), label);
        assertNotNull(label, v);
        v.performClick(); // Switch toggles even without an OnClickListener.
    }

    private void press(Dialog dialog, int key, boolean down) {
        assertTrue(dialog.dispatchKeyEvent(new KeyEvent(1, 61, down ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP,
                key, 0, 0, 0, 0, 0, InputDevice.SOURCE_GAMEPAD)));
    }

    private void axes(Dialog dialog, float hat, float trigger) {
        MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
        coords.setAxisValue(MotionEvent.AXIS_HAT_X, hat);
        coords.setAxisValue(MotionEvent.AXIS_GAS, trigger);
        MotionEvent event = MotionEvent.obtain(0, 50, MotionEvent.ACTION_MOVE, 1,
                new MotionEvent.PointerProperties[]{new MotionEvent.PointerProperties()},
                new MotionEvent.PointerCoords[]{coords}, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_JOYSTICK, 0);
        try { assertTrue(dialog.dispatchGenericMotionEvent(event)); }
        finally { event.recycle(); }
    }

    @Test public void touchAndControllerLearnEditDisableAndRemove() {
        try (var control = Robolectric.buildActivity(AppCompatActivity.class)) {
            control.get().setTheme(R.style.SettingsTheme);
            control.setup();
            var activity = control.get();
            var prefs = PreferenceManager.getDefaultSharedPreferences(activity);
            prefs.edit().clear().commit();
            Preference pref = new Preference(activity);
            Dialog dialog = new ControllerLayerDialog(activity, prefs, pref);
            dialog.show();
            tap(dialog, "Set layer button");
            press(dialog, KeyEvent.KEYCODE_DPAD_LEFT, true);
            press(dialog, KeyEvent.KEYCODE_DPAD_LEFT, false);
            assertEquals(LEFT_FLAG, ControllerLayer.Config.read(prefs).layer);
            tap(dialog, "Add binding");
            press(dialog, KeyEvent.KEYCODE_BUTTON_X, true);
            press(dialog, KeyEvent.KEYCODE_BUTTON_X, false);
            assertFalse(ControllerLayer.Config.read(prefs).active());
            press(dialog, KeyEvent.KEYCODE_DPAD_LEFT, true);
            axes(dialog, 0, 0);
            press(dialog, KeyEvent.KEYCODE_BUTTON_X, true);
            press(dialog, KeyEvent.KEYCODE_DPAD_LEFT, false);
            press(dialog, KeyEvent.KEYCODE_BUTTON_X, false);
            tap(dialog, "A");
            assertEquals((Integer) 65, ControllerLayer.Config.read(prefs).bindings.get(X_FLAG));
            tap(dialog, "D-pad Left + X / Square  →  A");
            tap(dialog, "F12");
            tap(dialog, "Enable layer");
            assertFalse(ControllerLayer.Config.read(prefs).active());
            dialog.dismiss();
            dialog = new ControllerLayerDialog(activity, prefs, pref);
            dialog.show();
            tap(dialog, "Enable layer");
            assertTrue(ControllerLayer.Config.read(prefs).active());
            tap(dialog, "D-pad Left + X / Square  →  F12");
            tap(dialog, "Remove binding");
            assertTrue(ControllerLayer.Config.read(prefs).bindings.isEmpty());
            dialog.dismiss();
        }
    }

    @Test public void analogR2AndHatCanBeLearnedWithoutKeyEvents() {
        try (var control = Robolectric.buildActivity(AppCompatActivity.class)) {
            control.get().setTheme(R.style.SettingsTheme);
            control.setup();
            var activity = control.get();
            var prefs = PreferenceManager.getDefaultSharedPreferences(activity);
            prefs.edit().clear().commit();
            Dialog dialog = new ControllerLayerDialog(activity, prefs, new Preference(activity));
            dialog.show();
            tap(dialog, "Set layer button");
            axes(dialog, 0, .8f);
            axes(dialog, 0, 0);
            tap(dialog, "Add binding");
            axes(dialog, 0, .5f);
            axes(dialog, -1, 1);
            axes(dialog, 0, .5f);
            axes(dialog, 0, 0);
            tap(dialog, "Space");
            assertEquals((Integer) 32, ControllerLayer.Config.read(prefs).bindings.get(LEFT_FLAG));
            dialog.dismiss();
        }
    }

    @Test public void volumeOnlyBindingsPersistEditAndRestorePhoneAudio() {
        try (var control = Robolectric.buildActivity(AppCompatActivity.class)) {
            control.get().setTheme(R.style.SettingsTheme);
            control.setup();
            var activity = control.get();
            var prefs = PreferenceManager.getDefaultSharedPreferences(activity);
            prefs.edit().clear().commit();
            Preference preference = new Preference(activity);
            Dialog dialog = new ControllerLayerDialog(activity, prefs, preference);
            dialog.show();
            tap(dialog, activity.getString(R.string.phone_volume_binding, "Volume Up", "Phone audio"));
            tap(dialog, "A");
            tap(dialog, activity.getString(R.string.phone_volume_binding, "Volume Down", "Phone audio"));
            tap(dialog, "F12");
            dialog.dismiss();
            var config = PreferenceConfiguration.readPreferences(activity).controllerLayer;
            assertFalse(config.active());
            assertEquals((Integer) 65, config.volumeBindings.get(ControllerLayer.PHONE_UP));
            assertEquals((Integer) 123, config.volumeBindings.get(ControllerLayer.PHONE_DOWN));
            dialog = new ControllerLayerDialog(activity, prefs, preference);
            dialog.show();
            tap(dialog, activity.getString(R.string.phone_volume_binding, "Volume Up", "A"));
            tap(dialog, "Space");
            tap(dialog, activity.getString(R.string.phone_volume_binding, "Volume Down", "F12"));
            tap(dialog, "Remove binding");
            assertNotNull(find(dialog.getWindow().getDecorView(), activity.getString(R.string.phone_volume_binding, "Volume Down", "Phone audio")));
            config = ControllerLayer.Config.read(prefs);
            assertEquals(1, config.volumeBindings.size());
            assertEquals((Integer) 32, config.volumeBindings.get(ControllerLayer.PHONE_UP));
            dialog.dismiss();
        }
    }
}
