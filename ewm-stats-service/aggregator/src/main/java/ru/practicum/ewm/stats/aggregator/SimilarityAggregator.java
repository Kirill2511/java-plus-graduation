package ru.practicum.ewm.stats.aggregator;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import ru.practicum.ewm.stats.avro.ActionTypeAvro;
import ru.practicum.ewm.stats.avro.AvroSerde;
import ru.practicum.ewm.stats.avro.EventSimilarityAvro;
import ru.practicum.ewm.stats.avro.UserActionAvro;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class SimilarityAggregator {
    private static final double VIEW_WEIGHT = 0.4;
    private static final double REGISTER_WEIGHT = 0.8;
    private static final double LIKE_WEIGHT = 1.0;

    private final KafkaTemplate<String, byte[]> kafkaTemplate;
    private final Map<Long, Map<Long, Double>> eventUserWeights = new HashMap<>();
    private final Map<Long, Double> eventWeightSums = new HashMap<>();
    private final Map<Long, Map<Long, Double>> minWeightSums = new HashMap<>();

    @Value("${stats.kafka.topics.events-similarity:stats.events-similarity.v1}")
    private String eventSimilarityTopic;

    @KafkaListener(topics = "${stats.kafka.topics.user-actions:stats.user-actions.v1}")
    public synchronized void onUserAction(byte[] payload) {
        UserActionAvro action = AvroSerde.deserialize(payload, UserActionAvro.getClassSchema());
        long eventId = action.getEventId();
        long userId = action.getUserId();
        double newWeight = weightOf(action.getActionType());

        Map<Long, Double> userWeightsForEvent = eventUserWeights.computeIfAbsent(eventId, ignored -> new HashMap<>());
        double oldWeight = userWeightsForEvent.getOrDefault(userId, 0.0);
        if (newWeight <= oldWeight) {
            return;
        }

        Map<Long, Double> otherEventWeights = findOtherEventWeights(userId, eventId);
        userWeightsForEvent.put(userId, newWeight);
        eventWeightSums.merge(eventId, newWeight - oldWeight, Double::sum);

        for (Map.Entry<Long, Double> entry : otherEventWeights.entrySet()) {
            long otherEventId = entry.getKey();
            double otherWeight = entry.getValue();
            double minDelta = Math.min(newWeight, otherWeight) - Math.min(oldWeight, otherWeight);
            double newMinSum = getMinWeightSum(eventId, otherEventId) + minDelta;
            putMinWeightSum(eventId, otherEventId, newMinSum);

            double denominator = Math.sqrt(eventWeightSums.getOrDefault(eventId, 0.0)
                    * eventWeightSums.getOrDefault(otherEventId, 0.0));
            if (denominator <= 0.0 || newMinSum <= 0.0) {
                continue;
            }

            sendSimilarity(eventId, otherEventId, newMinSum / denominator, action.getTimestamp());
        }
    }

    private Map<Long, Double> findOtherEventWeights(long userId, long eventId) {
        Map<Long, Double> result = new HashMap<>();
        for (Map.Entry<Long, Map<Long, Double>> entry : eventUserWeights.entrySet()) {
            if (entry.getKey().equals(eventId)) {
                continue;
            }
            Double weight = entry.getValue().get(userId);
            if (weight != null) {
                result.put(entry.getKey(), weight);
            }
        }
        return result;
    }

    private double weightOf(ActionTypeAvro actionType) {
        return switch (actionType) {
            case VIEW -> VIEW_WEIGHT;
            case REGISTER -> REGISTER_WEIGHT;
            case LIKE -> LIKE_WEIGHT;
        };
    }

    private double getMinWeightSum(long eventA, long eventB) {
        long first = Math.min(eventA, eventB);
        long second = Math.max(eventA, eventB);
        return minWeightSums.getOrDefault(first, Map.of()).getOrDefault(second, 0.0);
    }

    private void putMinWeightSum(long eventA, long eventB, double sum) {
        long first = Math.min(eventA, eventB);
        long second = Math.max(eventA, eventB);
        minWeightSums.computeIfAbsent(first, ignored -> new HashMap<>()).put(second, sum);
    }

    private void sendSimilarity(long eventA, long eventB, double score, Instant timestamp) {
        long first = Math.min(eventA, eventB);
        long second = Math.max(eventA, eventB);
        EventSimilarityAvro similarity = EventSimilarityAvro.newBuilder()
                .setEventA(first)
                .setEventB(second)
                .setScore(score)
                .setTimestamp(timestamp)
                .build();
        kafkaTemplate.send(eventSimilarityTopic, first + ":" + second, AvroSerde.serialize(similarity));
    }
}
