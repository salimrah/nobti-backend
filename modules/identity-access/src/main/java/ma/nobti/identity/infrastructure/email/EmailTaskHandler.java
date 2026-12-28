package ma.nobti.identity.infrastructure.email;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.service.EmailQueue;
import ma.nobti.identity.domain.service.EmailSender;
import ma.nobti.shared.infra.event.task.EventTaskHandler;
import ma.nobti.shared.infra.event.task.EventTasks;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class EmailTaskHandler implements EventTaskHandler<EmailTaskHandler.Email>, EmailQueue {

    private final EmailSender sender;
    private final EventTasks tasks;

    public record Email(String to, String subject, String body) {}

    @Override
    public void add(String to, String subject, String body) {
        tasks.add(name(), new Email(to, subject, body));
    }

    @Override
    public String name() {
        return "email";
    }

    @Override
    public List<Class<? extends Email>> types() {
        return List.of(Email.class);
    }

    @Override
    public void handle(Email email) {
        sender.send(email.to(), email.subject(), email.body());
    }

    @Override
    public boolean external() {
        return true;
    }
}
