package com.limelight.binding.input;

import android.app.Activity;
import android.app.Application;
import android.view.InputDevice;
import android.view.KeyEvent;

import androidx.preference.PreferenceManager;

import com.limelight.binding.input.driver.AbstractController;
import com.limelight.nvstream.NvConnection;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.shadows.ShadowMoonBridge;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static com.limelight.binding.input.ControllerLayer.*;
import static com.limelight.nvstream.input.ControllerPacket.*;
import static com.limelight.nvstream.input.KeyboardPacket.*;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Config(sdk = 33, application = Application.class, shadows = ShadowMoonBridge.class)
@RunWith(RobolectricTestRunner.class)
public class ControllerLayerTest {
    private final NvConnection conn = mock(NvConnection.class);
    private final ControllerLayer.Config config = new ControllerLayer.Config();

    private ControllerLayer layer() {
        config.layer = LEFT_FLAG;
        config.bindings.put(X_FLAG, (int) 'A');
        return new ControllerLayer(config, conn, 16);
    }

    private void verifyKey(int key, byte direction) {
        verify(conn).sendKeyboardInput((short) (0x8000 | key), direction, (byte) 0, (byte) 0);
    }

    @Test public void layerFirstReleaseNeverLeaksSquareOrRetriggersIt() {
        ControllerLayer l = layer();
        assertEquals(LEFT_FLAG, l.filter(0, LEFT_FLAG));
        for (int i = 0; i < 20; i++) assertEquals(LEFT_FLAG | X_FLAG, l.filter(0, LEFT_FLAG | X_FLAG | B_FLAG));
        verifyKey('A', KEY_DOWN);
        assertEquals(LEFT_FLAG | X_FLAG, l.filter(0, X_FLAG));
        verifyKey('A', KEY_UP);
        l.filter(0, LEFT_FLAG | X_FLAG);
        l.filter(0, 0);
        verifyNoMoreInteractions(conn);
        assertEquals(LEFT_FLAG, l.filter(0, X_FLAG));
    }

    @Test public void pressingLayerSecondDoesNotStealExistingGamepadPress() {
        ControllerLayer l = layer();
        l.filter(0, X_FLAG);
        assertEquals(LEFT_FLAG, l.filter(0, LEFT_FLAG | X_FLAG));
        l.filter(0, LEFT_FLAG);
        verifyNoInteractions(conn);
        l.filter(0, LEFT_FLAG | X_FLAG);
        l.filter(0, LEFT_FLAG);
        verifyKey('A', KEY_DOWN);
        verifyKey('A', KEY_UP);
    }

    @Test public void controllersAreIndependentAndSharedKeysReleaseOnce() {
        config.bindings.put(B_FLAG, (int) 'A');
        ControllerLayer l = layer();
        l.filter(0, LEFT_FLAG);
        l.filter(1, X_FLAG);
        verifyNoInteractions(conn);
        l.filter(0, LEFT_FLAG | X_FLAG | B_FLAG);
        l.filter(1, LEFT_FLAG | B_FLAG);
        l.filter(0, LEFT_FLAG | X_FLAG);
        l.filter(0, 0);
        verifyKey('A', KEY_DOWN);
        verifyNoMoreInteractions(conn);
        l.releaseAll();
        l.releaseAll();
        verifyKey('A', KEY_UP);
        verifyNoMoreInteractions(conn);
    }

    @Test public void focusLossReleasesKeysAndBackgroundReportsDoNotRestartThem() {
        ControllerLayer l = layer();
        l.filter(0, LEFT_FLAG | X_FLAG);
        l.setFocused(false);
        l.filter(0, LEFT_FLAG | X_FLAG);
        l.setFocused(true);
        l.filter(0, LEFT_FLAG | X_FLAG);
        l.filter(0, 0);
        verifyKey('A', KEY_DOWN);
        verifyKey('A', KEY_UP);
        verifyNoMoreInteractions(conn);
    }

    @Test public void disabledLayerPassesButtonsAndTriggersUnchanged() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            PreferenceConfiguration prefs = PreferenceConfiguration.readPreferences(activity);
            prefs.controllerLayer.layer = RT;
            prefs.controllerLayer.bindings.put(X_FLAG, (int) 'A');
            prefs.controllerLayer.enabled = false;
            ControllerHandler h = new ControllerHandler(activity, conn, null, prefs);
            try {
                h.reportOscState(X_FLAG, (short) 0, (short) 0, (short) 0, (short) 0, (byte) 38, (byte) 255);
                verify(conn).sendControllerInput(anyShort(), anyShort(), eq(X_FLAG), eq((byte) 38), eq((byte) 255),
                        anyShort(), anyShort(), anyShort(), anyShort());
                verifyNoMoreInteractions(conn);
            } finally { h.destroy(); }
        }
    }

    @Test public void secondBindingReceivesHeldShift() {
        config.bindings.put(LB_FLAG, 0xA0);
        ControllerLayer l = layer();
        l.filter(0, LEFT_FLAG | LB_FLAG);
        l.filter(0, LEFT_FLAG | LB_FLAG | X_FLAG);
        verify(conn).sendKeyboardInput((short) 0x8041, KEY_DOWN, MODIFIER_SHIFT, (byte) 0);
        l.filter(0, LEFT_FLAG | LB_FLAG);
        verify(conn).sendKeyboardInput((short) 0x8041, KEY_UP, MODIFIER_SHIFT, (byte) 0);
        l.releaseAll();
        verifyKey(0xA0, KEY_UP);
    }

    @Test public void everyPickerChoiceRoundTripsAndInvalidBindingsAreIgnored() {
        var prefs = PreferenceManager.getDefaultSharedPreferences(org.robolectric.RuntimeEnvironment.getApplication());
        prefs.edit().clear().commit();
        assertFalse(ControllerLayer.Config.read(prefs).active());
        config.layer = LS_CLK_FLAG;
        for (int key : KEYS.keySet()) {
            assertTrue(key > 0 && key < 256);
            for (int button : BUTTONS.keySet()) {
                assertEquals(1, Integer.bitCount(button));
                if (button != config.layer) config.bindings.put(button, key);
            }
            config.save(prefs);
            assertEquals(config.bindings, ControllerLayer.Config.read(prefs).bindings);
        }
        prefs.edit().putString(PREF, "1,4,4,65,7,67,32,999").apply();
        assertFalse(ControllerLayer.Config.read(prefs).active());
        prefs.edit().putString(PREF, "1,garbage,32,65").apply();
        assertFalse(ControllerLayer.Config.read(prefs).active());
    }

    private KeyEvent event(int action, int key) {
        return new KeyEvent(1, 51, action, key, 0, 0, 0, 0, 0, InputDevice.SOURCE_GAMEPAD);
    }

    @Test public void androidDpadLeftSquareSendsOnlyAAndNeutralControllerPackets() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            layer();
            config.save(PreferenceManager.getDefaultSharedPreferences(activity));
            ControllerHandler h = new ControllerHandler(activity, conn, null, PreferenceConfiguration.readPreferences(activity));
            try {
                h.handleButtonDown(event(0, KeyEvent.KEYCODE_DPAD_LEFT));
                h.handleButtonDown(event(0, KeyEvent.KEYCODE_BUTTON_X));
                h.handleButtonDown(event(0, KeyEvent.KEYCODE_BUTTON_X));
                verifyKey('A', KEY_DOWN);
                h.handleButtonUp(event(1, KeyEvent.KEYCODE_DPAD_LEFT));
                verifyKey('A', KEY_UP);
                h.handleButtonUp(event(1, KeyEvent.KEYCODE_BUTTON_X));
                verify(conn, times(5)).sendControllerInput(anyShort(), anyShort(), eq(0), eq((byte) 0), eq((byte) 0),
                        anyShort(), anyShort(), anyShort(), anyShort());
                verifyNoMoreInteractions(conn);
            } finally { h.destroy(); }
        }
    }

    @Test public void usbTriggerLayerKeepsUnrelatedAnalogInputAndReleasesOnDisconnect() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            PreferenceConfiguration prefs = PreferenceConfiguration.readPreferences(activity);
            prefs.controllerLayer.layer = RT;
            prefs.controllerLayer.bindings.put(LS_CLK_FLAG, (int) 'F');
            ControllerHandler h = new ControllerHandler(activity, conn, null, prefs);
            AbstractController device = mock(AbstractController.class);
            when(device.getControllerId()).thenReturn(7);
            try {
                h.deviceAdded(device);
                h.reportControllerState(7, 0, 0, 0, 0, 0, .5f, .6f);
                h.reportControllerState(7, LS_CLK_FLAG | RB_FLAG, 0, 0, 0, 0, .5f, 1);
                verifyKey('F', KEY_DOWN);
                verify(conn).sendControllerInput(anyShort(), anyShort(), eq(RB_FLAG), eq((byte) 127), eq((byte) 0),
                        anyShort(), anyShort(), anyShort(), anyShort());
                h.deviceRemoved(device);
                verifyKey('F', KEY_UP);
            } finally { h.destroy(); }
        }
    }

    @Test public void triggerAsTargetStaysHiddenThroughReleaseAndStreamStopLiftsKeys() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            PreferenceConfiguration prefs = PreferenceConfiguration.readPreferences(activity);
            prefs.controllerLayer.layer = LS_CLK_FLAG;
            prefs.controllerLayer.bindings.put(LT, 112);
            ControllerHandler h = new ControllerHandler(activity, conn, null, prefs);
            try {
                h.reportOscState(LS_CLK_FLAG, (short) 0, (short) 0, (short) 0, (short) 0, (byte) 255, (byte) 0);
                verifyKey(112, KEY_DOWN);
                h.stop();
                verifyKey(112, KEY_UP);
                verify(conn).sendControllerInput(anyShort(), anyShort(), eq(0), eq((byte) 0), eq((byte) 0),
                        anyShort(), anyShort(), anyShort(), anyShort());
            } finally { h.destroy(); }
        }
    }
}
