package ma.nobti.assist.domain;

/** What a language model helps with. Each one has its own switch in the console. */
public enum AiFeature {

    PRICE_LIST("ai-price-list");

    private final String flag;

    AiFeature(String flag) {
        this.flag = flag;
    }

    public String flag() {
        return flag;
    }
}
