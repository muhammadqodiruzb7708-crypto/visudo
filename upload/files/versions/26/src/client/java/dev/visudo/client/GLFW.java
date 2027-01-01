package dev.visudo.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * Yangi Minecraft klaviatura raqamlarini boshqacha beradi (SDL). Mod sozlamalari eski raqamlarda saqlanadi: tugmalaringiz versiya
 * almashganda ham o'zgarmaydi, shuning uchun raqamlar shu yerda bir-biriga o'giriladi.
 */
public final class GLFW {
    public static final int GLFW_PRESS = 1, GLFW_MOD_SHIFT = InputConstants.MOD_SHIFT, GLFW_MOD_CONTROL = InputConstants.MOD_CONTROL;
    public static final int GLFW_KEY_1 = 49, GLFW_KEY_9 = 57, GLFW_KEY_BACKSPACE = 259, GLFW_KEY_ENTER = 257, GLFW_KEY_ESCAPE = 256, GLFW_KEY_LEFT = 263, GLFW_KEY_RIGHT = 262, GLFW_KEY_UP = 265, GLFW_KEY_DOWN = 264, GLFW_KEY_LEFT_CONTROL = 341, GLFW_KEY_LEFT_SHIFT = 340, GLFW_KEY_RIGHT_SHIFT = 344, GLFW_KEY_SPACE = 32, GLFW_KEY_A = 65, GLFW_KEY_B = 66, GLFW_KEY_C = 67, GLFW_KEY_D = 68, GLFW_KEY_E = 69, GLFW_KEY_F = 70, GLFW_KEY_G = 71, GLFW_KEY_H = 72, GLFW_KEY_I = 73, GLFW_KEY_J = 74, GLFW_KEY_K = 75, GLFW_KEY_L = 76, GLFW_KEY_M = 77, GLFW_KEY_N = 78, GLFW_KEY_O = 79, GLFW_KEY_P = 80, GLFW_KEY_Q = 81, GLFW_KEY_R = 82, GLFW_KEY_S = 83, GLFW_KEY_T = 84, GLFW_KEY_U = 85, GLFW_KEY_V = 86, GLFW_KEY_W = 87, GLFW_KEY_X = 88, GLFW_KEY_Y = 89, GLFW_KEY_Z = 90;
    /** Juftliklar: modnikidagi raqam, o'yindagi raqam. */
    private static final int[] PAIRS = {
        65, 4, 66, 5, 67, 6, 68, 7, 69, 8, 70, 9, 71, 10, 72, 11, 73, 12, 74, 13, 75, 14, 76, 15,
        77, 16, 78, 17, 79, 18, 80, 19, 81, 20, 82, 21, 83, 22, 84, 23, 85, 24, 86, 25, 87, 26, 88, 27,
        89, 28, 90, 29, 48, 39, 49, 30, 50, 31, 51, 32, 52, 33, 53, 34, 54, 35, 55, 36, 56, 37, 57, 38,
        290, 58, 291, 59, 292, 60, 293, 61, 294, 62, 295, 63, 296, 64, 297, 65, 298, 66, 299, 67, 300, 68, 301, 69,
        302, 104, 303, 105, 304, 106, 305, 107, 306, 108, 307, 109, 308, 110, 309, 111, 310, 112, 311, 113, 312, 114, 313, 115,
        32, 44, 39, 52, 44, 54, 45, 45, 46, 55, 47, 56, 59, 51, 61, 46, 91, 47, 92, 49, 93, 48, 96, 53,
        256, 41, 257, 40, 258, 43, 259, 42, 260, 73, 261, 76, 262, 79, 263, 80, 264, 81, 265, 82, 266, 75, 267, 78,
        268, 74, 269, 77, 280, 57, 281, 71, 282, 83, 283, 70, 284, 72, 330, 220, 332, 85, 334, 87, 335, 88, 336, 103,
        340, 225, 341, 224, 342, 226, 343, 227, 344, 229, 345, 228, 346, 230, 347, 231, 320, 98, 321, 89, 322, 90, 323, 91,
        324, 92, 325, 93, 326, 94, 327, 95, 328, 96, 329, 97
    };

    private GLFW() {
    }

    public static int glfwGetKey(long window, int key) {
        int k = scan(key);
        return k >= 0 && InputConstants.isKeyDown(k) ? GLFW_PRESS : 0;
    }

    /** Modnikidagi raqamdan o'yindagisi; topilmasa -1. */
    public static int scan(int key) {
        for (int i = 0; i < PAIRS.length; i += 2) if (PAIRS[i] == key) return PAIRS[i + 1];
        return -1;
    }

    public static int key(KeyEvent e) {
        for (int i = 0; i < PAIRS.length; i += 2) if (PAIRS[i + 1] == e.key()) return PAIRS[i];
        return -1;
    }

    public static int mouse(int button) {
        return button == 0 ? InputConstants.MOUSE_BUTTON_LEFT : button == 1 ? InputConstants.MOUSE_BUTTON_RIGHT : InputConstants.MOUSE_BUTTON_MIDDLE;
    }

    /** 0 - chap, 1 - o'ng, 2 - o'rta. */
    public static int button(MouseButtonEvent e) {
        return e.button() == InputConstants.MOUSE_BUTTON_LEFT ? 0 : e.button() == InputConstants.MOUSE_BUTTON_RIGHT ? 1 : e.button() == InputConstants.MOUSE_BUTTON_MIDDLE ? 2 : e.button() - 1;
    }
}
