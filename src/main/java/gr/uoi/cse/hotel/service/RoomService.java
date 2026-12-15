package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.Room;
import gr.uoi.cse.hotel.repository.RoomRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class RoomService {

    private final RoomRepository rooms;
    private final AuditLog audit;

    public RoomService(RoomRepository rooms, AuditLog audit){
        this.rooms = rooms;
        this.audit = audit;
    }

    public List<Room> allRooms() {
        return rooms.findAll();

    }

    //for lookup in manager
    public Room getRoom(Long id){
        return rooms.findById(id).orElseThrow(() -> new
                IllegalArgumentException("Room not found"));
    }

    public List<Room> activeRooms() {
        return rooms.findByActiveTrueOrderByNumber();

    }

    public void markRoomClean(Long id, boolean inspected, String employee) {
        Room r = rooms.findById(id).orElseThrow(() -> new IllegalArgumentException("Room not found"));
        if (!inspected)
            throw new IllegalArgumentException("Room inspection is required");
        r.setClean(true);
        rooms.save(r);
        audit.record("ROOM", id, "CLEANED", employee, "room=" + r.getNumber());

    }

    //needed after checkin/chekout
    public void markRoomDirty(Room room){
        room.setClean(false);
        rooms.save(room);
    }
}
