package ru.practicum.ewm.stats.analyzer.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.ewm.stats.analyzer.model.EventSimilarity;
import ru.practicum.ewm.stats.analyzer.model.EventSimilarityId;
import ru.practicum.ewm.stats.analyzer.model.UserInteraction;
import ru.practicum.ewm.stats.analyzer.model.UserInteractionId;
import ru.practicum.ewm.stats.analyzer.repository.EventSimilarityRepository;
import ru.practicum.ewm.stats.analyzer.repository.UserInteractionRepository;
import ru.practicum.ewm.stats.avro.ActionTypeAvro;
import ru.practicum.ewm.stats.avro.EventSimilarityAvro;
import ru.practicum.ewm.stats.avro.UserActionAvro;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecommendationService {
    private static final double VIEW_WEIGHT = 0.4;
    private static final double REGISTER_WEIGHT = 0.8;
    private static final double LIKE_WEIGHT = 1.0;

    private final UserInteractionRepository interactionRepository;
    private final EventSimilarityRepository similarityRepository;

    @Transactional
    public void saveUserAction(UserActionAvro action) {
        UserInteractionId id = new UserInteractionId(action.getUserId(), action.getEventId());
        UserInteraction interaction = interactionRepository.findById(id).orElseGet(() -> UserInteraction.builder()
                .userId(action.getUserId())
                .eventId(action.getEventId())
                .weight(0.0)
                .lastInteractionAt(Instant.EPOCH)
                .build());

        double newWeight = weightOf(action.getActionType());
        if (newWeight > interaction.getWeight()) {
            interaction.setWeight(newWeight);
        }
        if (action.getTimestamp().isAfter(interaction.getLastInteractionAt())) {
            interaction.setLastInteractionAt(action.getTimestamp());
        }
        interactionRepository.save(interaction);
    }

    @Transactional
    public void saveSimilarity(EventSimilarityAvro eventSimilarity) {
        long first = Math.min(eventSimilarity.getEventA(), eventSimilarity.getEventB());
        long second = Math.max(eventSimilarity.getEventA(), eventSimilarity.getEventB());
        EventSimilarityId id = new EventSimilarityId(first, second);
        EventSimilarity similarity = similarityRepository.findById(id).orElseGet(() -> EventSimilarity.builder()
                .eventA(first)
                .eventB(second)
                .score(0.0)
                .updatedAt(Instant.EPOCH)
                .build());

        similarity.setScore(eventSimilarity.getScore());
        similarity.setUpdatedAt(eventSimilarity.getTimestamp());
        similarityRepository.save(similarity);
    }

    public List<RecommendedEvent> getSimilarEvents(long eventId, long userId, int maxResults) {
        if (maxResults <= 0) {
            return List.of();
        }
        Set<Long> interacted = interactedEvents(userId);
        return similarityRepository.findByEventId(eventId).stream()
                .map(similarity -> new RecommendedEvent(otherEvent(similarity, eventId), similarity.getScore()))
                .filter(event -> !interacted.contains(event.eventId()))
                .sorted(Comparator.comparingDouble(RecommendedEvent::score).reversed())
                .limit(maxResults)
                .toList();
    }

    public List<RecommendedEvent> getRecommendationsForUser(long userId, int maxResults) {
        if (maxResults <= 0) {
            return List.of();
        }
        List<UserInteraction> recentInteractions = interactionRepository
                .findByUserIdOrderByLastInteractionAtDesc(userId, PageRequest.of(0, maxResults));
        if (recentInteractions.isEmpty()) {
            return List.of();
        }

        List<UserInteraction> allInteractions = interactionRepository.findByUserId(userId);
        Set<Long> interacted = new HashSet<>();
        Map<Long, Double> userWeights = new HashMap<>();
        for (UserInteraction interaction : allInteractions) {
            interacted.add(interaction.getEventId());
            userWeights.put(interaction.getEventId(), interaction.getWeight());
        }

        Set<Long> recentEventIds = new HashSet<>();
        for (UserInteraction interaction : recentInteractions) {
            recentEventIds.add(interaction.getEventId());
        }

        Map<Long, Double> candidateBestSimilarity = new HashMap<>();
        for (EventSimilarity similarity : similarityRepository.findByAnyEventIdIn(recentEventIds)) {
            Long candidate = candidateFromRecent(similarity, recentEventIds);
            if (candidate != null && !interacted.contains(candidate)) {
                candidateBestSimilarity.merge(candidate, similarity.getScore(), Math::max);
            }
        }

        return candidateBestSimilarity.entrySet().stream()
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .limit(maxResults)
                .map(entry -> new RecommendedEvent(entry.getKey(), predictScore(entry.getKey(), userWeights, maxResults)))
                .filter(event -> event.score() > 0.0)
                .sorted(Comparator.comparingDouble(RecommendedEvent::score).reversed())
                .limit(maxResults)
                .toList();
    }

    public Map<Long, Double> getInteractionsCount(List<Long> eventIds) {
        if (eventIds == null || eventIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Double> result = new HashMap<>();
        for (Long eventId : eventIds) {
            result.put(eventId, 0.0);
        }
        for (Object[] row : interactionRepository.sumWeightsByEventIds(eventIds)) {
            result.put((Long) row[0], ((Number) row[1]).doubleValue());
        }
        return result;
    }

    private double predictScore(long candidateEventId, Map<Long, Double> userWeights, int maxNeighbours) {
        List<EventSimilarity> nearest = similarityRepository.findByEventId(candidateEventId).stream()
                .filter(similarity -> userWeights.containsKey(otherEvent(similarity, candidateEventId)))
                .sorted(Comparator.comparingDouble(EventSimilarity::getScore).reversed())
                .limit(maxNeighbours)
                .toList();

        double weightedSum = 0.0;
        double similaritySum = 0.0;
        for (EventSimilarity similarity : nearest) {
            long interactedEventId = otherEvent(similarity, candidateEventId);
            double similarityScore = similarity.getScore();
            weightedSum += similarityScore * userWeights.get(interactedEventId);
            similaritySum += similarityScore;
        }
        return similaritySum == 0.0 ? 0.0 : weightedSum / similaritySum;
    }

    private Set<Long> interactedEvents(long userId) {
        Set<Long> result = new HashSet<>();
        for (UserInteraction interaction : interactionRepository.findByUserId(userId)) {
            result.add(interaction.getEventId());
        }
        return result;
    }

    private Long candidateFromRecent(EventSimilarity similarity, Set<Long> recentEventIds) {
        boolean firstRecent = recentEventIds.contains(similarity.getEventA());
        boolean secondRecent = recentEventIds.contains(similarity.getEventB());
        if (firstRecent && !secondRecent) {
            return similarity.getEventB();
        }
        if (secondRecent && !firstRecent) {
            return similarity.getEventA();
        }
        return null;
    }

    private long otherEvent(EventSimilarity similarity, long eventId) {
        return similarity.getEventA().equals(eventId) ? similarity.getEventB() : similarity.getEventA();
    }

    private double weightOf(ActionTypeAvro actionType) {
        return switch (actionType) {
            case VIEW -> VIEW_WEIGHT;
            case REGISTER -> REGISTER_WEIGHT;
            case LIKE -> LIKE_WEIGHT;
        };
    }
}
