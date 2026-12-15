package com.limelight;

import android.app.Activity;
import android.app.Application;
import android.view.InputDevice;
import android.view.KeyEvent;

import androidx.lifecycle.Lifecycle;
import androidx.preference.PreferenceManager;

import com.limelight.binding.input.ControllerHandler;
import com.limelight.binding.input.ControllerLayer;
import com.limelight.nvstream.NvConnection;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.shadows.ShadowMoonBridge;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import static android.view.KeyEvent.*;
import static com.limelight.binding.input.ControllerLayer.*;
import static com.limelight.nvstream.input.ControllerPacket.*;
import static com.limelight.nvstream.input.KeyboardPacket.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

@Config(sdk = 33, application = Application.class, shadows = ShadowMoonBridge.class)
@RunWith(RobolectricTestRunner.class)
public class PhoneVolumeTest {
    private final NvConnection conn = mock(NvConnection.class);

    private KeyEvent event(int code, int action, int repeat, int flags) {
        return new KeyEvent(0, 40, action, code, repeat, 0, 0, 0, flags, InputDevice.SOURCE_KEYBOARD);
    }

    private KeyEvent up(int action) {
        return event(KEYCODE_VOLUME_UP, action, 0, 0);
    }

    private KeyEvent down(int action) {
        return event(KEYCODE_VOLUME_DOWN, action, 0, 0);
    }

    private void verifyKey(int key, byte direction) {
        verify(conn).sendKeyboardInput((short) (0x8000 | key), direction, (byte) 0, (byte) 0);
    }

    @Test public void onlyFocusedResumedConnectedGameInterceptsVolume() {
        Game game = mock(Game.class);
        Lifecycle lifecycle = mock(Lifecycle.class);
        ControllerHandler handler = mock(ControllerHandler.class);
        ReflectionHelpers.setField(game, "controllerHandler", handler);
        when(game.getLifecycle()).thenReturn(lifecycle);
        when(game.hasWindowFocus()).thenReturn(true);
        when(lifecycle.getCurrentState()).thenReturn(Lifecycle.State.RESUMED);
        when(handler.handlePhoneVolumeKey(any())).thenReturn(true);
        doCallRealMethod().when(game).handlePhoneVolumeKey(any());
        assertFalse(game.handlePhoneVolumeKey(up(ACTION_DOWN)));
        game.connected = true;
        when(game.hasWindowFocus()).thenReturn(false);
        assertFalse(game.handlePhoneVolumeKey(up(ACTION_DOWN)));
        when(game.hasWindowFocus()).thenReturn(true);
        when(lifecycle.getCurrentState()).thenReturn(Lifecycle.State.STARTED);
        assertFalse(game.handlePhoneVolumeKey(up(ACTION_DOWN)));
        when(lifecycle.getCurrentState()).thenReturn(Lifecycle.State.RESUMED);
        when(game.isInPictureInPictureMode()).thenReturn(true);
        assertFalse(game.handlePhoneVolumeKey(down(ACTION_DOWN)));
        when(game.isInPictureInPictureMode()).thenReturn(false);
        assertFalse(game.handlePhoneVolumeKey(event(KEYCODE_VOLUME_MUTE, ACTION_DOWN, 0, 0)));
        verifyNoInteractions(handler);
        assertTrue(game.handlePhoneVolumeKey(up(ACTION_DOWN)));
        assertTrue(game.handlePhoneVolumeKey(down(ACTION_DOWN)));
        verify(handler, times(2)).handlePhoneVolumeKey(any());
    }

    @Test public void unboundButtonAndExternalKeyboardPassThroughAndRepeatsNeverDuplicate() {
        try (var control = Robolectric.buildActivity(Activity.class).setup()) {
            var prefs = PreferenceConfiguration.readPreferences(control.get());
            prefs.controllerLayer.volumeBindings.put(PHONE_UP, (int) 'A');
            var h = new ControllerHandler(control.get(), conn, null, prefs);
            try {
                assertFalse(h.handlePhoneVolumeKey(down(ACTION_DOWN)));
                assertFalse(h.handlePhoneVolumeKey(down(ACTION_UP)));
                KeyEvent external = mock(KeyEvent.class);
                InputDevice device = mock(InputDevice.class);
                when(external.getDevice()).thenReturn(device);
                when(external.getKeyCode()).thenReturn(KEYCODE_VOLUME_UP);
                when(device.getName()).thenReturn("USB Keyboard");
                when(device.isExternal()).thenReturn(true);
                assertFalse(h.handlePhoneVolumeKey(external));
                assertFalse(h.handlePhoneVolumeKey(event(KEYCODE_VOLUME_UP, ACTION_DOWN, 3, 0)));
                verifyNoInteractions(conn);
                assertTrue(h.handlePhoneVolumeKey(up(ACTION_DOWN)));
                assertTrue(h.handlePhoneVolumeKey(event(KEYCODE_VOLUME_UP, ACTION_DOWN, 1, 0)));
                verifyKey('A', KEY_DOWN);
                assertTrue(h.handlePhoneVolumeKey(event(KEYCODE_VOLUME_UP, ACTION_UP, 0, FLAG_CANCELED)));
                verifyKey('A', KEY_UP);
                verifyNoMoreInteractions(conn);
            } finally { h.destroy(); }
        }
    }

    @Test public void volumeAndControllerCanHoldTheSameKeyAndUpgradeKeepsOldSettings() {
        try (var control = Robolectric.buildActivity(Activity.class).setup()) {
            var p = PreferenceManager.getDefaultSharedPreferences(control.get());
            p.edit().putString(PREF, "1,4,16384,65").commit();
            var config = ControllerLayer.Config.read(p);
            assertTrue(config.volumeBindings.isEmpty());
            config.volumeBindings.put(PHONE_DOWN, (int) 'A');
            config.save(p);
            var prefs = PreferenceConfiguration.readPreferences(control.get());
            assertTrue(prefs.controllerLayer.active());
            var h = new ControllerHandler(control.get(), conn, null, prefs);
            try {
                assertTrue(h.handlePhoneVolumeKey(down(ACTION_DOWN)));
                h.reportOscState(LEFT_FLAG | X_FLAG, (short) 0, (short) 0, (short) 0, (short) 0, (byte) 0, (byte) 0);
                assertTrue(h.handlePhoneVolumeKey(down(ACTION_UP)));
                verifyKey('A', KEY_DOWN);
                verify(conn, never()).sendKeyboardInput(anyShort(), eq(KEY_UP), anyByte(), anyByte());
                h.stop();
                verifyKey('A', KEY_UP);
            } finally { h.destroy(); }
        }
    }

    @Test public void disabledControllerLayerDoesNotDisablePhoneAndFocusLossReleasesBoth() {
        try (var control = Robolectric.buildActivity(Activity.class).setup()) {
            var prefs = PreferenceConfiguration.readPreferences(control.get());
            prefs.controllerLayer.enabled = false;
            prefs.controllerLayer.layer = LEFT_FLAG;
            prefs.controllerLayer.bindings.put(X_FLAG, (int) 'X');
            prefs.controllerLayer.volumeBindings.put(PHONE_UP, (int) 'S');
            prefs.controllerLayer.volumeBindings.put(PHONE_DOWN, (int) 'D');
            var h = new ControllerHandler(control.get(), conn, null, prefs);
            try {
                h.reportOscState(LEFT_FLAG | X_FLAG, (short) 0, (short) 0, (short) 0, (short) 0, (byte) 0, (byte) 0);
                verify(conn).sendControllerInput(anyShort(), anyShort(), eq(LEFT_FLAG | X_FLAG),
                        anyByte(), anyByte(), anyShort(), anyShort(), anyShort(), anyShort());
                assertTrue(h.handlePhoneVolumeKey(up(ACTION_DOWN)));
                assertTrue(h.handlePhoneVolumeKey(down(ACTION_DOWN)));
                verifyKey('S', KEY_DOWN);
                verifyKey('D', KEY_DOWN);
                h.setLayerFocus(false);
                h.releasePhoneVolumeKeys();
                verifyKey('S', KEY_UP);
                verifyKey('D', KEY_UP);
                assertFalse(h.handlePhoneVolumeKey(up(ACTION_DOWN)));
                h.setLayerFocus(true);
                assertFalse(h.handlePhoneVolumeKey(up(ACTION_UP)));
                h.stop();
                assertFalse(h.handlePhoneVolumeKey(down(ACTION_DOWN)));
                verifyNoMoreInteractions(conn);
            } finally { h.destroy(); }
        }
    }
}
