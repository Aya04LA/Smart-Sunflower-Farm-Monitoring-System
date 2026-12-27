package com.sunflower.farm;

import com.sunflower.farm.common.Database;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import java.sql.SQLException;

/**
 * Answers 503 when the database is unavailable, instead of pretending that a request worked.
 */
@Provider
public class DatabaseErrorMapper implements ExceptionMapper<SQLException> {

    @Override
    public Response toResponse(SQLException e) {
        System.err.println("❌ Database error: " + Database.reason(e));
        return Response.status(Response.Status.SERVICE_UNAVAILABLE)
                .type(MediaType.APPLICATION_JSON)
                .entity(new HumidityResource.MessageResponse("The database is not available right now"))
                .build();
    }
}
