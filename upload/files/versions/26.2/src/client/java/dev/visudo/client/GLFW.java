package dev.visudo.client;

import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/** 26.2 gacha o'yinning o'zi ham shu raqamlarni ishlatadi: o'girish shart emas. */
public final class GLFW {
    public static final int GLFW_PRESS = 1, GLFW_MOD_SHIFT = 1, GLFW_MOD_CONTROL = 2;
    public static final int GLFW_KEY_1 = 49, GLFW_KEY_9 = 57, GLFW_KEY_BACKSPACE = 259, GLFW_KEY_ENTER = 257, GLFW_KEY_ESCAPE = 256, GLFW_KEY_LEFT = 263, GLFW_KEY_RIGHT = 262, GLFW_KEY_UP = 265, GLFW_KEY_DOWN = 264, GLFW_KEY_LEFT_CONTROL = 341, GLFW_KEY_LEFT_SHIFT = 340, GLFW_KEY_RIGHT_SHIFT = 344, GLFW_KEY_SPACE = 32, GLFW_KEY_A = 65, GLFW_KEY_B = 66, GLFW_KEY_C = 67, GLFW_KEY_D = 68, GLFW_KEY_E = 69, GLFW_KEY_F = 70, GLFW_KEY_G = 71, GLFW_KEY_H = 72, GLFW_KEY_I = 73, GLFW_KEY_J = 74, GLFW_KEY_K = 75, GLFW_KEY_L = 76, GLFW_KEY_M = 77, GLFW_KEY_N = 78, GLFW_KEY_O = 79, GLFW_KEY_P = 80, GLFW_KEY_Q = 81, GLFW_KEY_R = 82, GLFW_KEY_S = 83, GLFW_KEY_T = 84, GLFW_KEY_U = 85, GLFW_KEY_V = 86, GLFW_KEY_W = 87, GLFW_KEY_X = 88, GLFW_KEY_Y = 89, GLFW_KEY_Z = 90;

    private GLFW() {
    }

    public static int glfwGetKey(long window, int key) {
        return org.lwjgl.glfw.GLFW.glfwGetKey(window, key);
    }

    public static int scan(int key) {
        return key;
    }

    public static int key(KeyEvent e) {
        return e.key();
    }

    public static int mouse(int button) {
        return button;
    }

    public static int button(MouseButtonEvent e) {
        return e.button();
    }
}
