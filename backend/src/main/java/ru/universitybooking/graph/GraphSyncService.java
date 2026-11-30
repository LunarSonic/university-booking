package ru.universitybooking.graph;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tinkerpop.gremlin.driver.Client;
import org.springframework.stereotype.Service;
import ru.universitybooking.dto.GraphSyncResult;
import ru.universitybooking.store.UniversityServiceStore;
import ru.universitybooking.store.BookingStore;
import ru.universitybooking.document.BookingDocument;
import ru.universitybooking.document.UniversityServiceDocument;

import java.time.Instant;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class GraphSyncService {

    private final Client gremlinClient;
    private final UniversityServiceStore universityServiceStore;
    private final BookingStore bookingStore;

    public GraphSyncResult syncAll() {
        int services = 0, rooms = 0, users = 0, bookings = 0, edges = 0;
        List<String> errors = new ArrayList<>();
        for (UniversityServiceDocument svc : universityServiceStore.findAll()) {
            try {
                upsertServiceVertex(svc.getId(), svc.getName(), svc.getDescription() != null ? svc.getDescription() : "");
                services++;
            } catch (Exception e) {
                errors.add("service:" + svc.getId() + " -> " + e.getMessage());
            }
        }
        Set<Long> syncedUsers = new HashSet<>();
        Set<Integer> syncedRooms = new HashSet<>();
        for (BookingDocument booking : bookingStore.findAll()) {
            try {
                if (booking.getUserId() != null && !syncedUsers.contains(booking.getUserId())) {
                    upsertUserVertex(booking.getUserId());
                    syncedUsers.add(booking.getUserId());
                    users++;
                }
                if (booking.getRoom() != null && !syncedRooms.contains(booking.getRoom())) {
                    upsertRoomVertex(booking.getRoom().longValue(), booking.getRoom());
                    syncedRooms.add(booking.getRoom());
                    rooms++;
                }
                String status = resolveStatus(booking);
                String bDate = booking.getBookingDate() != null ? Instant.ofEpochSecond(booking.getBookingDate().getSeconds()).toString() : "";
                upsertBookingVertex(booking.getId(), status, bDate);
                bookings++;
                if (booking.getServiceId() != null) {
                    upsertEdge("booking", booking.getId(), "books", "service", booking.getServiceId());
                    edges++;
                }
                if (booking.getUserId() != null) {
                    upsertEdge("booking", booking.getId(), "booked_by", "user", booking.getUserId());
                    edges++;
                }
                if (booking.getServiceId() != null && booking.getRoom() != null) {
                    upsertEdge("service", booking.getServiceId(), "available_in", "room", booking.getRoom().longValue());
                    edges++;
                }
            } catch (Exception e) {
                errors.add("booking:" + booking.getId() + " -> " + e.getMessage());
            }
        }
        return new GraphSyncResult(services, users, rooms, bookings, edges, errors);
    }

    private void upsertServiceVertex(Long id, String name, String description) throws Exception {
        String script = "g.V().has('service','sourceId',sid)" +
                ".fold().coalesce(" +
                "unfold().property('name',sname).property('description',sdesc).property('active',true)," +
                "addV('service').property('sourceId',sid).property('name',sname)" +
                "    .property('description',sdesc).property('active',true)" +
                ").property('syncedAt',ts).iterate()";
        gremlinClient.submit(script, Map.of("sid", id, "sname", name, "sdesc", description, "ts", Instant.now().toString())).all().get();
    }

    private void upsertUserVertex(Long userId) throws Exception {
        String script = "g.V().has('user','sourceId',uid)" +
                ".fold().coalesce(unfold()," +
                "addV('user').property('sourceId',uid).property('name','user-'+uid)" +
                ").property('syncedAt',ts).iterate()";
        gremlinClient.submit(script, Map.of("uid", userId, "ts", Instant.now().toString())).all().get();
    }

    private void upsertRoomVertex(Long sourceId, int roomNumber) throws Exception {
        String script = "g.V().has('room','sourceId',rid)" +
                ".fold().coalesce(unfold()," +
                "addV('room').property('sourceId',rid).property('capacity',0)" +
                ").property('syncedAt',ts).iterate()";
        gremlinClient.submit(script, Map.of("rid", sourceId, "ts", Instant.now().toString())).all().get();
    }

    private void upsertBookingVertex(Long id, String status, String bookingDate) throws Exception {
        String script = "g.V().has('booking','sourceId',bid)" +
                ".fold().coalesce(" +
                "unfold().property('status',bstatus).property('bookingDate',bdate)," +
                "addV('booking').property('sourceId',bid).property('status',bstatus).property('bookingDate',bdate)" +
                ").property('syncedAt',ts).iterate()";
        gremlinClient.submit(script, Map.of("bid", id, "bstatus", status, "bdate", bookingDate, "ts", Instant.now().toString())).all().get();
    }

    private void upsertEdge(String fromLabel, Long fromId, String edgeLabel,
                             String toLabel, Long toId) throws Exception {
        String script = "g.V().has(flabel,'sourceId',fid).as('a')" +
                ".V().has(tlabel,'sourceId',tid)" +
                ".coalesce(__.in(elabel).where(eq('a'))," +
                "    addE(elabel).from('a').property('addedAt',ts)" +
                ").iterate()";
        gremlinClient.submit(script, Map.of(
                "flabel", fromLabel, "fid", fromId,
                "tlabel", toLabel, "tid", toId,
                "elabel", edgeLabel, "ts", Instant.now().toString())).all().get();
    }

    private String resolveStatus(BookingDocument booking) {
        if (booking.getStatus() != null && booking.getStatus().getCode() != null) {
            return booking.getStatus().getCode();
        }
        return booking.getStatusCode() != null ? booking.getStatusCode() : "UNKNOWN";
    }
}
