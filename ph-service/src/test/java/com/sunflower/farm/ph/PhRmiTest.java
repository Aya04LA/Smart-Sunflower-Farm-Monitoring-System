package com.sunflower.farm.ph;

import com.sunflower.farm.common.AlertTracker;
import com.sunflower.farm.common.Database;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Calls the service through a real RMI registry. */
class PhRmiTest {

    private IPhService service(Database database, int port) throws Exception {
        System.setProperty("java.rmi.server.hostname", "localhost");
        DatabaseManager db = new DatabaseManager(database);
        PhSensor sensor = new PhSensor(db, new AlertTracker("PH", "PH-001", alert -> { }, Runnable::run), new Random(1));
        Registry registry = LocateRegistry.createRegistry(port, null, PhRMIServer.LOCAL_ONLY);
        PhServiceImpl implementation = new PhServiceImpl(sensor, db);
        registry.rebind("PhService", implementation);
        return (IPhService) LocateRegistry.getRegistry("localhost", port).lookup("PhService");
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    @Test
    void readingsTravelOverRmi() throws Exception {
        IPhService remote = service(TestDatabase.create(), freePort());
        assertEquals(5, remote.simulateReadings(5));
        PhReading reading = remote.getCurrentReading();
        assertEquals(reading.getPhLevel(), remote.getPhLevel());
        assertEquals(6, remote.getAllReadings().size());
        assertTrue(remote.getStatus().startsWith("Status: " + reading.getStatus()));
    }

    @Test
    void databaseFailureReachesTheClient() throws Exception {
        IPhService remote = service(new Database("jdbc:h2:mem:none", "sa", ""), freePort());
        RemoteException e = assertThrows(RemoteException.class, () -> remote.getHistory(5));
        assertTrue(e.getMessage().contains("database is not available"), e.getMessage());
    }
}
