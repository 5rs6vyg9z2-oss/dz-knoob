package pessoal.spotify;

/** Teclas virtuais do Windows; cada função tem uma tecla própria. */
record KeyBindings(int up, int down, int playback) {
    static final KeyBindings DEFAULT = new KeyBindings(0xAF, 0xAE, 0xAD);

    KeyBindings {
        if (!allowed(up) || !allowed(down) || !allowed(playback)) {
            throw new IllegalArgumentException(
                    "Escolha uma tecla simples, como F8, F9 ou F10, ou botão central/lateral do mouse. Esc cancela; modificadores isolados não são aceitos.");
        }
        if (up == down || up == playback || down == playback) {
            throw new IllegalArgumentException(
                    "Esta tecla já está em outra função. Escolha três teclas diferentes.");
        }
    }

    static boolean allowed(int key) {
        return mouse(key)
                || key >= 8
                        && key <= 254
                        && key != 27
                        && key != 16
                        && key != 17
                        && key != 18
                        && key != 91
                        && key != 92
                        && !(key >= 160 && key <= 165);
    }

    static boolean mouse(int key) {
        return key == 4 || key == 5 || key == 6;
    }

    int key(int index) {
        return index == 0 ? up : index == 1 ? down : playback;
    }

    KeyBindings replace(int index, int key) {
        return new KeyBindings(
                index == 0 ? key : up, index == 1 ? key : down, index == 2 ? key : playback);
    }

    static String name(int key) {
        if (key == 4) {
            return "Mouse: botão central";
        }
        if (key == 5) {
            return "Mouse: lateral 1";
        }
        if (key == 6) {
            return "Mouse: lateral 2";
        }
        if (key == 0xAF) {
            return "Volume +";
        }
        if (key == 0xAE) {
            return "Volume −";
        }
        if (key == 0xAD) {
            return "Mute / toque";
        }
        if (key >= 0x70 && key <= 0x87) {
            return "F" + (key - 0x6F);
        }
        if (key >= 0x30 && key <= 0x5A) {
            return Character.toString((char) key);
        }
        return switch (key) {
            case 8 -> "Backspace";
            case 9 -> "Tab";
            case 13 -> "Enter";
            case 32 -> "Espaço";
            case 33 -> "Page Up";
            case 34 -> "Page Down";
            case 35 -> "End";
            case 36 -> "Home";
            case 37 -> "Seta esquerda";
            case 38 -> "Seta acima";
            case 39 -> "Seta direita";
            case 40 -> "Seta abaixo";
            case 45 -> "Insert";
            case 46 -> "Delete";
            case 0x13 -> "Pause/Break";
            case 0x91 -> "Scroll Lock";
            default -> java.awt.event.KeyEvent.getKeyText(key);
        };
    }
}
