package ma.nobti.identity.domain.service;

/** Turns personal data and codes into values that can be looked up, but not read. */
public interface HashService {
    String hash(String input);
}
