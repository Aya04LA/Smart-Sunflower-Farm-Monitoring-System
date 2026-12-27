package com.sunflower.farm;

import com.sunflower.farm.common.Database;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.sql.SQLException;

/**
 * REST API Resource for Humidity Monitoring.
 * GET requests only read; anything that stores or deletes data is a POST or DELETE.
 * A database failure becomes a 503 (see DatabaseErrorMapper).
 */
@Path("/humidity")
@Produces(MediaType.APPLICATION_JSON)
public class HumidityResource {

    private final HumiditySensor sensor;
    private final DatabaseManager db;

    public HumidityResource(HumiditySensor sensor, DatabaseManager db) {
        this.sensor = sensor;
        this.db = db;
    }

    /**
     * GET /humidity/current
     * Returns the sensor's latest reading
     */
    @GET
    @Path("/current")
    public HumidityReading getCurrentReading() throws SQLException {
        return sensor.current();
    }

    /**
     * GET /humidity/all
     * Returns the stored readings, newest first (at most 1000)
     */
    @GET
    @Path("/all")
    public Response getAllReadings() throws SQLException {
        return Response.ok(db.getRecent(Database.MAX_ROWS)).build();
    }

    /**
     * GET /humidity/history/{count}
     * Returns the last N readings (at most 1000)
     */
    @GET
    @Path("/history/{count}")
    public Response getHistory(@PathParam("count") int count) throws SQLException {
        return Response.ok(db.getRecent(count)).build();
    }

    /**
     * GET /humidity/status
     * Explains the latest reading
     */
    @GET
    @Path("/status")
    public StatusResponse getStatus() throws SQLException {
        HumidityReading latest = sensor.current();
        String message = switch (latest.getStatus()) {
            case "NORMAL" -> "All humidity levels are optimal for sunflowers";
            case "WARNING" -> "Humidity levels approaching critical thresholds";
            default -> "ALERT: Humidity levels outside safe range!";
        };
        return new StatusResponse(latest.getStatus(), message, latest.getSoilMoisture(), latest.getAirHumidity());
    }

    /**
     * POST /humidity/reading
     * Adds a reading by hand, for example {"soilMoisture": 20, "airHumidity": 50}.
     * Only the two measurements are used: the service decides the time and the status.
     */
    @POST
    @Path("/reading")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response addReading(NewReading input) throws SQLException {
        if (input == null || !isPercentage(input.soilMoisture) || !isPercentage(input.airHumidity)) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(new MessageResponse("soilMoisture and airHumidity are required, each from 0 to 100"))
                    .build();
        }
        HumidityReading saved = sensor.submit(new HumidityReading(input.soilMoisture, input.airHumidity));
        return Response.status(Response.Status.CREATED).entity(saved).build();
    }

    /**
     * POST /humidity/simulate/{minutes}
     * Fills in one reading for each of the last N minutes (at most 1000)
     */
    @POST
    @Path("/simulate/{minutes}")
    public MessageResponse simulateReadings(@PathParam("minutes") int minutes) throws SQLException {
        return new MessageResponse("Simulated " + sensor.simulatePast(minutes) + " readings");
    }

    /**
     * DELETE /humidity/clear
     * Clears all readings from the database
     */
    @DELETE
    @Path("/clear")
    public MessageResponse clearReadings() throws SQLException {
        return new MessageResponse("Cleared " + db.clearAllReadings() + " readings from database");
    }

    /** False for null and NaN as well. */
    private static boolean isPercentage(Double value) {
        return value != null && value >= 0 && value <= 100;
    }

    // Helper classes for JSON
    public static class NewReading {
        public Double soilMoisture;
        public Double airHumidity;
    }

    public static class StatusResponse {
        public String status;
        public String message;
        public double soilMoisture;
        public double airHumidity;

        public StatusResponse(String status, String message, double soilMoisture, double airHumidity) {
            this.status = status;
            this.message = message;
            this.soilMoisture = soilMoisture;
            this.airHumidity = airHumidity;
        }
    }

    public static class MessageResponse {
        public String message;

        public MessageResponse(String message) {
            this.message = message;
        }
    }
}
