package codeatlas.school;

public enum Role {
    LEHRER("Lehrkraft"), SCHUELER("Schülerin / Schüler");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
