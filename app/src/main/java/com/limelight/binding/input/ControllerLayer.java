package com.limelight.binding.input;

import android.content.SharedPreferences;
import android.view.KeyEvent;

import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.input.KeyboardPacket;

import java.util.LinkedHashMap;
import java.util.Map;

import static com.limelight.nvstream.input.ControllerPacket.*;

/** Local layer configuration and per-stream button transitions. */
public final class ControllerLayer {
    public static final String PREF = "controller_layer";
    // Negative preference IDs cannot collide with the positive gamepad flags.
    public static final int PHONE_UP = -1, PHONE_DOWN = -2;
    // Local-only bits, outside the protocol's controller flags.
    static final int LT = 1 << 28, RT = 1 << 29;
    public static final Map<Integer, String> BUTTONS = new LinkedHashMap<>();
    public static final Map<Integer, String> KEYS = new LinkedHashMap<>();

    static {
        BUTTONS.put(LEFT_FLAG, "D-pad Left");
        BUTTONS.put(RIGHT_FLAG, "D-pad Right");
        BUTTONS.put(UP_FLAG, "D-pad Up");
        BUTTONS.put(DOWN_FLAG, "D-pad Down");
        BUTTONS.put(A_FLAG, "A / Cross");
        BUTTONS.put(B_FLAG, "B / Circle");
        BUTTONS.put(X_FLAG, "X / Square");
        BUTTONS.put(Y_FLAG, "Y / Triangle");
        BUTTONS.put(LB_FLAG, "L1 / LB");
        BUTTONS.put(RB_FLAG, "R1 / RB");
        BUTTONS.put(LT, "L2 / LT");
        BUTTONS.put(RT, "R2 / RT");
        BUTTONS.put(LS_CLK_FLAG, "L3");
        BUTTONS.put(RS_CLK_FLAG, "R3");
        BUTTONS.put(PLAY_FLAG, "Start / Options");
        BUTTONS.put(BACK_FLAG, "Select / Back");
        BUTTONS.put(SPECIAL_BUTTON_FLAG, "Guide");
        BUTTONS.put(TOUCHPAD_FLAG, "Touchpad click");
        BUTTONS.put(MISC_FLAG, "Share");
        BUTTONS.put(PADDLE1_FLAG, "Paddle 1");
        BUTTONS.put(PADDLE2_FLAG, "Paddle 2");
        BUTTONS.put(PADDLE3_FLAG, "Paddle 3");
        BUTTONS.put(PADDLE4_FLAG, "Paddle 4");

        // Windows virtual keys, as used by KeyboardTranslator and the stream protocol.
        for (int k = 'A'; k <= 'Z'; k++) KEYS.put(k, Character.toString((char) k));
        for (int k = '0'; k <= '9'; k++) KEYS.put(k, Character.toString((char) k));
        KEYS.put(32, "Space");
        KEYS.put(13, "Enter");
        KEYS.put(27, "Esc");
        KEYS.put(9, "Tab");
        KEYS.put(8, "Backspace");
        KEYS.put(20, "Caps Lock");
        KEYS.put(0xA0, "L Shift");
        KEYS.put(0xA1, "R Shift");
        KEYS.put(0xA2, "L Ctrl");
        KEYS.put(0xA3, "R Ctrl");
        KEYS.put(0xA4, "L Alt");
        KEYS.put(0xA5, "R Alt");
        KEYS.put(0x5B, "L Win");
        KEYS.put(0x5C, "R Win");
        KEYS.put(0x5D, "Menu");
        KEYS.put(37, "Left");
        KEYS.put(38, "Up");
        KEYS.put(39, "Right");
        KEYS.put(40, "Down");
        KEYS.put(36, "Home");
        KEYS.put(35, "End");
        KEYS.put(33, "Page Up");
        KEYS.put(34, "Page Down");
        KEYS.put(45, "Insert");
        KEYS.put(46, "Delete");
        KEYS.put(44, "Print Screen");
        KEYS.put(145, "Scroll Lock");
        KEYS.put(19, "Pause");
        for (int i = 1; i <= 24; i++) KEYS.put(0x6F + i, "F" + i);
        KEYS.put(0xC0, "`");
        KEYS.put(0xBD, "-");
        KEYS.put(0xBB, "=");
        KEYS.put(0xDB, "[");
        KEYS.put(0xDD, "]");
        KEYS.put(0xDC, "\\");
        KEYS.put(0xBA, ";");
        KEYS.put(0xDE, "'");
        KEYS.put(0xBC, ",");
        KEYS.put(0xBE, ".");
        KEYS.put(0xBF, "/");
        KEYS.put(0xE2, "ISO \\");
        KEYS.put(144, "Num Lock");
        for (int i = 0; i <= 9; i++) KEYS.put(96 + i, "Num " + i);
        KEYS.put(111, "Num /");
        KEYS.put(106, "Num *");
        KEYS.put(109, "Num -");
        KEYS.put(107, "Num +");
        KEYS.put(110, "Num .");
        KEYS.put(173, "Mute");
        KEYS.put(174, "Volume −");
        KEYS.put(175, "Volume +");
        KEYS.put(176, "Next track");
        KEYS.put(177, "Prev track");
        KEYS.put(178, "Stop");
        KEYS.put(179, "Play / pause");
    }

    public static final class Config {
        public boolean enabled = true;
        public int layer;
        public final Map<Integer, Integer> bindings = new LinkedHashMap<>();

        public final Map<Integer, Integer> volumeBindings = new LinkedHashMap<>();

        public boolean active() {
            return enabled && layer != 0 && !bindings.isEmpty();
        }

        // Keep the whole mapping in one preference so profile overrides are atomic.
        public void save(SharedPreferences prefs) {
            StringBuilder value = new StringBuilder(enabled ? "1" : "0").append(',').append(layer);
            appendBindings(value, bindings);
            appendBindings(value, volumeBindings);
            prefs.edit().putString(PREF, value.toString()).apply();
        }

        private static void appendBindings(StringBuilder value, Map<Integer, Integer> entries) {
            for (Map.Entry<Integer, Integer> binding : entries.entrySet()) {
                value.append(',').append(binding.getKey()).append(',').append(binding.getValue());
            }
        }

        public static Config read(SharedPreferences prefs) {
            Config config = new Config();
            String value = prefs.getString(PREF, "");
            if (value.isEmpty()) return config;
            try {
                String[] fields = value.split(",");
                if (fields.length < 2 || fields.length % 2 != 0) return config;
                config.enabled = fields[0].equals("1");
                config.layer = Integer.parseInt(fields[1]);
                if (config.layer != 0 && !BUTTONS.containsKey(config.layer)) return new Config();
                for (int i = 2; i < fields.length; i += 2) {
                    int button = Integer.parseInt(fields[i]);
                    int key = Integer.parseInt(fields[i + 1]);
                    if (!KEYS.containsKey(key)) continue;
                    if (button == PHONE_UP || button == PHONE_DOWN) {
                        config.volumeBindings.put(button, key);
                    } else if (config.layer != 0 && button != config.layer && BUTTONS.containsKey(button)) {
                        config.bindings.put(button, key);
                    }
                }
            } catch (NumberFormatException e) {
                return new Config();
            }
            return config;
        }
    }

    private final NvConnection connection;
    private final int layer;
    private final int[] keys = new int[32];
    private final int[] owners = new int[256];
    private final Map<Integer, Integer> volumeBindings;
    private final Map<Integer, Integer> heldVolumeKeys = new LinkedHashMap<>();
    private int bound;
    private boolean focused = true;
    private final int[] previous, suppressed, active;

    ControllerLayer(Config config, NvConnection connection, int count) {
        this.connection = connection;
        volumeBindings = new LinkedHashMap<>(config.volumeBindings);
        layer = config.active() ? config.layer : 0;
        for (Map.Entry<Integer, Integer> binding : config.bindings.entrySet()) {
            int button = binding.getKey();
            bound |= button;
            keys[Integer.numberOfTrailingZeros(button)] = binding.getValue();
        }
        previous = new int[count];
        suppressed = new int[count];
        active = new int[count];
    }

    static int buttons(int flags, byte lt, byte rt) {
        // ControllerHandler already applies the device's trigger dead zone.
        return flags | (lt != 0 ? LT : 0) | (rt != 0 ? RT : 0);
    }

    boolean hasControllerLayer() {
        return layer != 0;
    }

    boolean layerDown(int buttons) {
        return (buttons & layer) != 0;
    }

    synchronized boolean consumes(int controller, int button) {
        return ((layer | suppressed[controller]) & button) != 0;
    }

    /** Returns the controls to remove from this gamepad packet. */
    synchronized int filter(int controller, int buttons) {
        if (!hasControllerLayer()) return 0;
        // A button already held before the layer stays a normal gamepad button.
        int pressed = layerDown(buttons) ? buttons & ~previous[controller] & bound : 0;
        previous[controller] = buttons;
        // Releasing the layer first lifts the key, but must never synthesize a gamepad press.
        suppressed[controller] = (suppressed[controller] & buttons) | pressed;
        // USB drivers may still report input while a dialog owns focus.
        if (!focused) pressed = 0;
        int held = layerDown(buttons) ? (active[controller] & buttons) | pressed : 0;
        int released = active[controller] & ~held;
        active[controller] = held;
        // Multiple bindings (or controllers) can hold the same host key.
        for (int bits = pressed; bits != 0; bits &= bits - 1) {
            press(keys[Integer.numberOfTrailingZeros(bits)]);
        }
        for (int bits = released; bits != 0; bits &= bits - 1) {
            release(keys[Integer.numberOfTrailingZeros(bits)]);
        }
        return layer | suppressed[controller];
    }

    // Share host key ownership with controller chords, including held modifiers.
    private void press(int key) {
        if (owners[key]++ == 0) send(key, KeyboardPacket.KEY_DOWN);
    }

    private void release(int key) {
        if (--owners[key] == 0) send(key, KeyboardPacket.KEY_UP);
    }

    synchronized boolean handleVolumeKey(KeyEvent event) {
        if (!focused) return false;
        int button;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_VOLUME_UP: button = PHONE_UP; break;
            case KeyEvent.KEYCODE_VOLUME_DOWN: button = PHONE_DOWN; break;
            default: return false;
        }
        Integer key = volumeBindings.get(button);
        if (key == null) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            // Never start a binding halfway through a hold that began outside the stream.
            if (heldVolumeKeys.containsKey(button)) return true;
            if (event.getRepeatCount() != 0 || event.isCanceled()) return false;
            heldVolumeKeys.put(button, key);
            press(key);
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_UP && heldVolumeKeys.remove(button) != null) {
            release(key);
            return true;
        }
        return false;
    }

    synchronized void releaseVolumeKeys() {
        for (int key : heldVolumeKeys.values()) release(key);
        heldVolumeKeys.clear();
    }

    private void send(int key, byte direction) {
        byte modifiers = 0;
        if (owners[0xA0] + owners[0xA1] > 0) modifiers |= KeyboardPacket.MODIFIER_SHIFT;
        if (owners[0xA2] + owners[0xA3] > 0) modifiers |= KeyboardPacket.MODIFIER_CTRL;
        if (owners[0xA4] + owners[0xA5] > 0) modifiers |= KeyboardPacket.MODIFIER_ALT;
        if (owners[0x5B] + owners[0x5C] > 0) modifiers |= KeyboardPacket.MODIFIER_META;
        connection.sendKeyboardInput((short) (0x8000 | key), direction, modifiers, (byte) 0);
    }

    synchronized void setFocused(boolean focused) {
        this.focused = focused;
        if (!focused) releaseAll();
    }

    synchronized void releaseAll() {
        releaseVolumeKeys();
        for (int i = 0; i < active.length; i++) filter(i, 0);
    }
}
