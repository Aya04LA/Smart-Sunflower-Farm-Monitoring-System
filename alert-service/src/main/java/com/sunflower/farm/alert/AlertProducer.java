package com.sunflower.farm.alert;

import com.sunflower.farm.common.Alert;
import com.sunflower.farm.common.AlertPublisher;

import java.util.Random;
import java.util.Scanner;

/**
 * Kafka Producer - Sends test alerts to the Kafka topic by hand.
 * The sensor services send their own alerts; this is for trying out Kafka without them.
 */
public class AlertProducer {

    /** Not a real sensor, so that no recovering sensor closes a test alert and vice versa. */
    static final String TEST_SENSOR = "MANUAL-TEST";
    private static final String[] TYPES = {"HUMIDITY", "TEMPERATURE", "PH", "WEATHER"};

    public static void main(String[] args) {
        System.out.println("════════════════════════════════════════════════════════════");
        System.out.println("🚨 Sunflower Farm - Alert Producer (Kafka)");
        System.out.println("════════════════════════════════════════════════════════════");

        try (AlertPublisher publisher = new AlertPublisher();
             Scanner scanner = new Scanner(System.in)) {

            System.out.println("📍 Kafka: " + AlertPublisher.BOOTSTRAP_SERVERS);
            System.out.println("📍 Topic: " + AlertPublisher.TOPIC);
            System.out.println();
            System.out.println("Alert Types:");
            System.out.println("  1. HUMIDITY_CRITICAL  - Soil moisture too low/high");
            System.out.println("  2. TEMPERATURE_HIGH   - Temperature above safe range");
            System.out.println("  3. PH_CRITICAL        - pH outside optimal range");
            System.out.println("  4. WEATHER_SEVERE     - Dangerous weather conditions");
            System.out.println("  5. AUTO_GENERATE      - Generate random alerts");
            System.out.println("  6. RESOLVE            - Close all test alerts");
            System.out.println("  7. EXIT               - Quit");
            System.out.println("════════════════════════════════════════════════════════════");
            System.out.println();

            while (true) {
                System.out.print("Select option (1-7): ");
                if (!scanner.hasNextLine()) {
                    break;
                }
                String choice = scanner.nextLine().trim();

                if (choice.equals("7")) {
                    System.out.println("👋 Shutting down producer...");
                    break;
                }

                Alert alert;

                switch (choice) {
                    case "1":
                        alert = new Alert("HUMIDITY", "CRITICAL",
                                "Soil moisture critically low at 35%!", TEST_SENSOR, 35.0);
                        alert.setRecommendation("Immediate irrigation required!");
                        break;
                    case "2":
                        alert = new Alert("TEMPERATURE", "HIGH",
                                "Air temperature exceeds 35°C!", TEST_SENSOR, 35.2);
                        alert.setRecommendation("Provide shade or increase ventilation");
                        break;
                    case "3":
                        alert = new Alert("PH", "CRITICAL",
                                "Soil pH at 5.2 - too acidic!", TEST_SENSOR, 5.2);
                        alert.setRecommendation("Add lime to raise pH to 6.0-7.5 range");
                        break;
                    case "4":
                        alert = new Alert("WEATHER", "HIGH",
                                "Severe wind speeds at 65 km/h!", TEST_SENSOR, 65.0);
                        alert.setRecommendation("Secure plants and check for damage");
                        break;
                    case "5":
                        System.out.println("🔄 Generating 5 random alerts...");
                        for (int i = 0; i < 5; i++) {
                            send(publisher, generateRandomAlert());
                        }
                        System.out.println();
                        continue;
                    case "6":
                        alert = new Alert("TEST", "LOW", "Test alerts closed", TEST_SENSOR, 0);
                        alert.setResolved(true);
                        break;
                    default:
                        System.out.println("❌ Invalid option\n");
                        continue;
                }

                send(publisher, alert);
                System.out.println();
            }

            System.out.println("✅ Producer shut down successfully");

        } catch (Exception e) {
            System.err.println("❌ Producer error: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /** AlertPublisher prints the confirmation, once Kafka has really stored the alert. */
    private static void send(AlertPublisher publisher, Alert alert) {
        try {
            publisher.send(alert);
        } catch (Exception e) {
            System.err.println("❌ Not sent. Is Kafka running? (" + e.getMessage() + ")");
        }
    }

    private static Alert generateRandomAlert() {
        Random random = new Random();
        String[] severities = {"MEDIUM", "HIGH", "CRITICAL"};
        return new Alert(TYPES[random.nextInt(TYPES.length)], severities[random.nextInt(severities.length)],
                "Random alert for testing", TEST_SENSOR, random.nextDouble() * 100);
    }
}
