package ma.nobti.identity.domain.service;

public interface SmsGateway {
    void sendSms(String toPhoneNumber, String messageBody);
}
