package ma.nobti.identity.domain.port;

public interface OtpCodeEncoder {
    String encode(String raw);
    boolean matches(String raw, String hash);
}
