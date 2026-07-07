package ru.practicum.ewm.stats.analyzer.kafka;

import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import ru.practicum.ewm.stats.analyzer.service.RecommendationService;
import ru.practicum.ewm.stats.avro.AvroSerde;
import ru.practicum.ewm.stats.avro.EventSimilarityAvro;
import ru.practicum.ewm.stats.avro.UserActionAvro;

@Component
@RequiredArgsConstructor
public class StatsKafkaConsumer {
    private final RecommendationService recommendationService;

    @KafkaListener(topics = "${stats.kafka.topics.user-actions:stats.user-actions.v1}")
    public void onUserAction(byte[] payload) {
        recommendationService.saveUserAction(AvroSerde.deserialize(payload, UserActionAvro.getClassSchema()));
    }

    @KafkaListener(topics = "${stats.kafka.topics.events-similarity:stats.events-similarity.v1}")
    public void onEventSimilarity(byte[] payload) {
        recommendationService.saveSimilarity(AvroSerde.deserialize(payload, EventSimilarityAvro.getClassSchema()));
    }
}
