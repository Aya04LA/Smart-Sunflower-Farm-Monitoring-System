package com.sunflower.farm.common;

/** Where alerts go: Kafka in the services, a plain list in the tests. */
public interface AlertSink {
    void send(Alert alert) throws Exception;
}
