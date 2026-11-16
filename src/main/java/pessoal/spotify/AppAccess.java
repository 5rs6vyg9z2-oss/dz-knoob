package pessoal.spotify;

/** Impede ações da bandeja e conclusão de autorizações pertencentes a um acesso encerrado. */
final class AppAccess {
    private static long generation;
    private static boolean active;

    static synchronized long begin() {
        active = false;
        return ++generation;
    }

    static synchronized void complete(long attempt, Main.Action save) throws Exception {
        if (attempt != generation) {
            throw new IllegalStateException("O acesso foi encerrado. Entre novamente.");
        }
        save.run();
        active = true;
    }

    static synchronized void resume() {
        generation++;
        active = true;
    }

    static synchronized void replace(long ticket, Main.Action save) throws Exception {
        require(ticket);
        save.run();
        generation++;
        active = true;
    }

    static synchronized void logout() {
        generation++;
        active = false;
    }

    static synchronized void cancel(long attempt, Main.Action clear) throws Exception {
        if (attempt == generation) {
            if (active) {
                clear.run();
            }
            generation++;
            active = false;
        }
    }

    static synchronized long ticket() {
        if (!active) {
            throw new IllegalStateException("Entre no aplicativo para continuar.");
        }
        return generation;
    }

    static synchronized void require(long ticket) {
        if (!active || ticket != generation) {
            throw new IllegalStateException("O acesso foi encerrado. Entre novamente.");
        }
    }

    static synchronized boolean active() {
        return active;
    }

    static synchronized long generation() {
        return generation;
    }
}
