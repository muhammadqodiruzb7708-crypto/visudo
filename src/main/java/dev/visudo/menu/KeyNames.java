package dev.visudo.menu;

/** Readable names for GLFW key codes (the numbers are fixed by GLFW, so this needs no game classes). */
public final class KeyNames {
    public static final int ESCAPE = 256, BACKSPACE = 259, DELETE = 261, RIGHT_SHIFT = 344;

    private KeyNames() {
    }

    public static String name(int key) {
        if (key < 0) return "Yo'q";
        if (key >= 65 && key <= 90) return String.valueOf((char) key);
        if (key >= 48 && key <= 57) return String.valueOf((char) key);
        if (key >= 290 && key <= 314) return "F" + (key - 289);
        if (key >= 320 && key <= 329) return "Num " + (key - 320);
        switch (key) {
            case 32: return "Space";
            case 39: return "'";
            case 44: return ",";
            case 45: return "-";
            case 46: return ".";
            case 47: return "/";
            case 59: return ";";
            case 61: return "=";
            case 91: return "[";
            case 92: return "\\";
            case 93: return "]";
            case 96: return "`";
            case 256: return "Esc";
            case 257: return "Enter";
            case 258: return "Tab";
            case 259: return "Backspace";
            case 260: return "Insert";
            case 261: return "Delete";
            case 262: return "O'ng";
            case 263: return "Chap";
            case 264: return "Pastga";
            case 265: return "Tepaga";
            case 266: return "Page Up";
            case 267: return "Page Down";
            case 268: return "Home";
            case 269: return "End";
            case 280: return "Caps Lock";
            case 330: return "Num .";
            case 331: return "Num /";
            case 332: return "Num *";
            case 333: return "Num -";
            case 334: return "Num +";
            case 335: return "Num Enter";
            case 340: return "Chap Shift";
            case 341: return "Chap Ctrl";
            case 342: return "Chap Alt";
            case 344: return "O'ng Shift";
            case 345: return "O'ng Ctrl";
            case 346: return "O'ng Alt";
            default: return "Tugma " + key;
        }
    }

    /** The key code for a typed name such as "G", "F6" or "num 1" (spaces and case do not matter); -1 for none, -2 if unknown. */
    public static int code(String text) {
        if (text == null) return -2;
        String s = text.trim().toLowerCase(java.util.Locale.ROOT).replace(" ", "");
        if (s.equals("none") || s.equals("yo'q") || s.equals("yoq") || s.equals("-")) return -1;
        if (s.isEmpty()) return -2;
        for (int i = 32; i <= 348; i++) {
            String n = name(i).toLowerCase(java.util.Locale.ROOT).replace(" ", "");
            if (n.startsWith("tugma")) continue;
            if (n.equals(s)) return i;
        }
        return -2;
    }
}
