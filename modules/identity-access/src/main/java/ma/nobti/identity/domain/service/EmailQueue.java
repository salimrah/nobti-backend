package ma.nobti.identity.domain.service;

/** Sends emails in the background, with retries. They go out only if the current transaction commits. */
public interface EmailQueue {

    void add(String to, String subject, String body);
}
