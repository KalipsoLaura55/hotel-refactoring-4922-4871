package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.HotelEvent;
import gr.uoi.cse.hotel.repository.EventRepository;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
public class AuditLog {

    private final EventRepository events;
    private final List<String> outbox = new CopyOnWriteArrayList<>();

    public AuditLog(EventRepository events){
        this.events = events;
    }

    public void record(String entityType, Long entityId, String action,
                       String actor, String details){
        record(entityType, entityId, action, actor, details, LocalDateTime.now());
    }

    public void record(String entityType, Long entityId, String action,
                       String actor, String details, LocalDateTime occuredAt){
        events.save(new HotelEvent(entityType, entityId, action, actor, details, occuredAt));
    }

    public void queueEmail(String to, String subject, String body){
        outbox.add("TO=" + to + "|SUBJECT=" + subject + "|BODY=" + body);
    }

    public List<HotelEvent> recentEvents() {
        return events.findTop100ByOrderByOccurredAtDesc();
    }

    public List<String> queuedEmails() {
        return List.copyOf(outbox);
    }

    public void clearOutbox(){
        outbox.clear();
    }
}
