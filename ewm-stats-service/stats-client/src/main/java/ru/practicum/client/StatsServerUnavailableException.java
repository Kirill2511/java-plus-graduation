package ru.practicum.client;

public class StatsServerUnavailableException extends RuntimeException {

    public StatsServerUnavailableException(String message) {
        super(message);
    }

    public StatsServerUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
