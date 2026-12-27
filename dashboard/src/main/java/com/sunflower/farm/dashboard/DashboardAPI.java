package com.sunflower.farm.dashboard;

import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/**
 * REST API for dashboard frontend
 */
@Path("/")
@Produces(MediaType.APPLICATION_JSON)
public class DashboardAPI {

    private final DashboardDataManager dataManager = DashboardDataManager.fromEnvironment();

    /** Everything the page shows: latest readings with their trend, alerts and counts. */
    @GET
    @Path("/dashboard")
    public Response getDashboardData() {
        return answer(dataManager::getDashboardData);
    }

    /** Readings of one sensor over the last hours (1 to 168), oldest first. */
    @GET
    @Path("/{sensor: humidity|temperature|ph|weather}/history")
    public Response getHistory(@PathParam("sensor") String sensor,
                               @QueryParam("hours") @DefaultValue("24") int hours) {
        return answer(() -> dataManager.getHistory(sensor, Math.max(1, Math.min(hours, 168))));
    }

    @GET
    @Path("/status")
    public Map<String, String> getStatus() {
        return Map.of("status", "online", "message", "Sunflower Farm Dashboard API is running", "version", "1.0");
    }

    private interface Query {
        Object run() throws SQLException;
    }

    /** A failed query is reported as 503. Empty data would look like a quiet farm. */
    private static Response answer(Query query) {
        try {
            return Response.ok(query.run()).header("Cache-Control", "no-store").build();
        } catch (SQLException e) {
            System.err.println("❌ Database error: " + e.getMessage());
            return Response.status(Response.Status.SERVICE_UNAVAILABLE)
                    .entity(Map.of("message", "The database is not available right now"))
                    .build();
        }
    }
}
