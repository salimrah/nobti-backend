package ma.nobti.identity.application.service;

import ma.nobti.identity.domain.port.OtpSender;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.exception.UnsupportedChannelException;
import ma.nobti.identity.domain.model.OtpChannel;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OtpSenderRegistry {

    private final List<OtpSender> otpSenders;
    private final Map<OtpChannel, OtpSender> otpSenderByChannel = new EnumMap<>(OtpChannel.class);

    @PostConstruct
    public void init() {
        for (OtpSender sender : otpSenders) {
            otpSenderByChannel.put(sender.channel(), sender);
        }
    }

    public OtpSender get(OtpChannel channel) {
        if(!otpSenderByChannel.containsKey(channel)) {
            throw new UnsupportedChannelException("No sender for channel: " + channel);
        }
        return otpSenderByChannel.get(channel);
    }

}

