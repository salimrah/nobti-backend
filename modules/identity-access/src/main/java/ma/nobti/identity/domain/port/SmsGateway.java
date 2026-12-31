package ma.nobti.identity.domain.port;

public interface SmsGateway {
    void sendSms(String toPhoneNumber, String messageBody);
}
