package ma.nobti.identity.domain.service;

public interface EmailSender {
    void send(String to, String subject, String body);
}
