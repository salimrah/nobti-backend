package ma.nobti.identity.domain.port;

public interface WhatsAppGateway {
    void sendMessage(String phoneNumber, String messageBody);
}
