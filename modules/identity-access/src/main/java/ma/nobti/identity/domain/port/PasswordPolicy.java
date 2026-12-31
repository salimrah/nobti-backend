package ma.nobti.identity.domain.port;

public interface PasswordPolicy {
    void validate(String rawPassword);
}
