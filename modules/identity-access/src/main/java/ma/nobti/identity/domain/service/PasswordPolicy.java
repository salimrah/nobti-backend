package ma.nobti.identity.domain.service;

public interface PasswordPolicy {
    void validate(String rawPassword);
}
