package pessoal.spotify;

/** Dois passos por pressão: sobe até Trabalho e, na próxima, volta até Música. */
final class HoldCycle {
    private String origin;

    String next(String active, int stage) {
        if (stage == 2 || origin == null) {
            origin = active;
        }
        return target(origin, stage);
    }

    static String target(String origin, int stage) {
        if (stage != 2 && stage != 3) {
            throw new IllegalArgumentException("Etapa inválida.");
        }
        if (origin.equals("Trabalho")) {
            return stage == 2 ? "Jogos" : "Música";
        }
        if (origin.equals("Jogos")) {
            return stage == 2 ? "Trabalho" : "Jogos";
        }
        return stage == 2 ? "Jogos" : "Trabalho";
    }

    static void verify() {
        HoldCycle cycle = new HoldCycle();
        if (!cycle.next("Música", 2).equals("Jogos")
                || !cycle.next("Jogos", 3).equals("Trabalho")
                || !cycle.next("Trabalho", 2).equals("Jogos")
                || !cycle.next("Jogos", 3).equals("Música")) {
            throw new AssertionError("Ciclo de ida/volta incorreto");
        }
        if (!cycle.next("Jogos", 2).equals("Trabalho")) {
            throw new AssertionError("Nova pressão em Jogos não entrou em Trabalho");
        }
        System.out.println(
                "HOLD_CYCLE_OK: Música → Jogos → Trabalho; nova pressão: Trabalho → Jogos → Música.");
    }
}
