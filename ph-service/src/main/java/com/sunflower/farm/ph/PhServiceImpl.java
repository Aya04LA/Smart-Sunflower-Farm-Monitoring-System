package com.sunflower.farm.ph;

import com.sunflower.farm.common.Database;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

/**
 * RMI Service Implementation for pH Monitoring
 *
 * IMPORTANT: Must extend UnicastRemoteObject for RMI
 */
public class PhServiceImpl extends UnicastRemoteObject implements IPhService {

    private final transient PhSensor sensor;
    private final transient DatabaseManager db;

    /**
     * Constructor must throw RemoteException
     */
    public PhServiceImpl(PhSensor sensor, DatabaseManager db) throws RemoteException {
        super(0, null, PhRMIServer.LOCAL_ONLY); // 0 = any free port
        this.sensor = sensor;
        this.db = db;
    }

    @Override
    public PhReading getCurrentReading() throws RemoteException {
        try {
            return sensor.current();
        } catch (SQLException e) {
            throw databaseUnavailable(e);
        }
    }

    @Override
    public double getPhLevel() throws RemoteException {
        return getCurrentReading().getPhLevel();
    }

    @Override
    public String getStatus() throws RemoteException {
        PhReading reading = getCurrentReading();
        String message = switch (reading.getStatus()) {
            case "NORMAL" -> "pH level optimal for sunflower growth (6.0-7.5)";
            case "WARNING" -> "pH level approaching critical range";
            default -> "ALERT: pH level outside safe range! Immediate action needed";
        };

        return String.format(Locale.ROOT, "Status: %s - %s (Current pH: %.2f)",
                reading.getStatus(), message, reading.getPhLevel());
    }

    @Override
    public List<PhReading> getHistory(int count) throws RemoteException {
        try {
            return db.getRecent(count);
        } catch (SQLException e) {
            throw databaseUnavailable(e);
        }
    }

    @Override
    public List<PhReading> getAllReadings() throws RemoteException {
        return getHistory(Database.MAX_ROWS);
    }

    @Override
    public int simulateReadings(int count) throws RemoteException {
        try {
            return sensor.simulatePast(count);
        } catch (SQLException e) {
            throw databaseUnavailable(e);
        }
    }

    /** Only the message is passed on: the client may not have the MySQL driver's classes. */
    private static RemoteException databaseUnavailable(SQLException e) {
        System.err.println("❌ Database error: " + Database.reason(e));
        return new RemoteException("The database is not available right now");
    }

    @Override
    public String getSoilAcidity() throws RemoteException {
        double ph = getPhLevel();
        if (ph < 6.5) {
            return "Acidic (pH " + String.format(Locale.ROOT, "%.2f", ph) + ")";
        } else if (ph > 7.5) {
            return "Alkaline (pH " + String.format(Locale.ROOT, "%.2f", ph) + ")";
        } else {
            return "Neutral (pH " + String.format(Locale.ROOT, "%.2f", ph) + ")";
        }
    }

    @Override
    public String getRecommendation() throws RemoteException {
        double ph = getPhLevel();

        if (ph < 5.5) {
            return "⚠️ Soil too acidic! Add lime (calcium carbonate) to raise pH. Target: 6.0-7.5";
        } else if (ph < 6.0) {
            return "⚡ Slightly acidic. Consider adding lime gradually. Monitor closely.";
        } else if (ph >= 6.0 && ph <= 7.5) {
            return "✅ Perfect pH for sunflowers! Maintain current soil management.";
        } else if (ph <= 8.0) {
            return "⚡ Slightly alkaline. Add sulfur or organic matter to lower pH.";
        } else {
            return "⚠️ Soil too alkaline! Add sulfur or acidic fertilizers. Target: 6.0-7.5";
        }
    }

    @Override
    public String ping() throws RemoteException {
        return "pH Monitoring Service is running! 🧪";
    }
}
