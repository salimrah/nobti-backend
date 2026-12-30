package ma.nobti.assist.domain;

/** The model gave no answer. */
public class ModelProblem extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public enum Kind { TIMEOUT, REFUSED }

    private final Kind kind;

    public ModelProblem(Kind kind, Throwable cause) {
        super(kind.name(), cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
