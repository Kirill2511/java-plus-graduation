package ru.practicum.ewm.comments.service;

import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.ewm.comments.dto.CommentDto;
import ru.practicum.ewm.comments.dto.NewCommentDto;
import ru.practicum.ewm.comments.mapper.CommentMapper;
import ru.practicum.ewm.comments.model.Comment;
import ru.practicum.ewm.comments.model.CommentLike;
import ru.practicum.ewm.comments.model.Sort;
import ru.practicum.ewm.comments.repository.CommentLikeRepository;
import ru.practicum.ewm.comments.repository.CommentRepository;
import ru.practicum.ewm.common.OffsetPageRequest;
import ru.practicum.ewm.error.ConflictException;
import ru.practicum.ewm.error.NotFoundException;
import ru.practicum.ewm.events.dto.EventShortDto;
import ru.practicum.ewm.events.model.EventState;
import ru.practicum.ewm.internal.EventParticipationDto;
import ru.practicum.ewm.internal.client.EventsClient;
import ru.practicum.ewm.internal.client.UserClient;
import ru.practicum.ewm.user.dto.UserDto;
import ru.practicum.ewm.user.dto.UserShortDto;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class CommentServiceImpl implements CommentService {
    private final CommentRepository commentRepository;
    private final CommentLikeRepository commentLikeRepository;
    private final UserClient userClient;
    private final EventsClient eventsClient;

    @Override
    public CommentDto createComment(Long userId, Long eventId, NewCommentDto newCommentDto) {
        log.info("Creating comment for user: {}, event: {}", userId, eventId);
        UserShortDto author = toShort(requireUser(userId));
        EventParticipationDto event = requireEvent(eventId);

        if (event.getState() != EventState.PUBLISHED) {
            throw new ConflictException("Comments are only allowed on published events.");
        }

        EventShortDto eventShort = requireEventShort(eventId);
        Comment comment = commentRepository.save(CommentMapper.toComment(newCommentDto, userId, eventId));
        log.debug("Comment created with id: {}", comment.getId());

        return CommentMapper.toCommentDto(comment, author, eventShort, 0L);
    }

    @Override
    public CommentDto updateComment(Long userId, Long commentId, NewCommentDto newCommentDto) {
        requireUser(userId);
        Comment comment = checkAndGetComment(commentId);
        log.info("Updating comment for user: {}, commentId: {}", userId, commentId);

        if (!comment.getAuthorId().equals(userId)) {
            throw new ConflictException("Only the author can edit the comment.");
        }

        comment.setText(newCommentDto.getText());
        comment.setEdited(LocalDateTime.now());

        return toDto(comment, commentLikeRepository.countByCommentId(comment.getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CommentDto> getCommentsByAuthorId(Long userId, Integer from, Integer size, Sort sort) {
        log.info("Getting comments from user sorted by likes: userId={}, from={}, size={}",
                userId, from, size);

        UserShortDto author = toShort(requireUser(userId));

        Pageable pageable = new OffsetPageRequest(from, size);

        Page<Comment> page = switch (sort) {
            case ASC -> commentRepository.findAllByAuthorIdOrderByLikesAsc(userId, pageable);
            case DESC -> commentRepository.findAllByAuthorIdOrderByLikesDesc(userId, pageable);
        };

        return toDtos(page.getContent(), Map.of(userId, author), null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CommentDto> getCommentsByEventId(Long eventId, Integer from, Integer size, Sort sort) {
        log.info("Getting comments for event sorted by likes: eventId={}, from={}, size={}",
                eventId, from, size);

        EventShortDto event = requireEventShort(eventId);

        Pageable pageable = new OffsetPageRequest(from, size);

        Page<Comment> page = switch (sort) {
            case ASC -> commentRepository.findAllByEventIdOrderByLikesAsc(eventId, pageable);
            case DESC -> commentRepository.findAllByEventIdOrderByLikesDesc(eventId, pageable);
        };

        return toDtos(page.getContent(), null, Map.of(eventId, event));
    }

    @Override
    @Transactional(readOnly = true)
    public CommentDto getCommentById(Long commentId) {
        log.info("Getting comment with id={}", commentId);
        Comment comment = checkAndGetComment(commentId);
        long countLikes = commentLikeRepository.countByCommentId(comment.getId());

        return toDto(comment, countLikes);
    }

    @Override
    public void deleteComment(Long userId, Long commentId) {
        log.info("Delete comment by a user: userId={}, commentId={}", userId, commentId);
        Comment comment = checkAndGetComment(commentId);
        if (!comment.getAuthorId().equals(userId)) {
            throw new ConflictException("Only author can delete the comment.");
        }

        commentLikeRepository.deleteAllByCommentId(commentId);
        commentRepository.deleteById(commentId);
    }

    @Override
    public void deleteComment(Long commentId) {
        log.info("Delete comment with id={}", commentId);
        checkAndGetComment(commentId);
        commentLikeRepository.deleteAllByCommentId(commentId);
        commentRepository.deleteById(commentId);
    }

    @Override
    public CommentDto addLike(Long userId, Long commentId) {
        requireUser(userId);
        Comment comment = checkAndGetComment(commentId);

        if (comment.getAuthorId().equals(userId)) {
            throw new ConflictException("You cannot like your own comment.");
        }

        if (commentLikeRepository.existsByUserIdAndCommentId(userId, commentId)) {
            throw new ConflictException("You already liked this comment");
        }

        CommentLike like = CommentLike.builder()
                .userId(userId)
                .comment(comment)
                .build();

        commentLikeRepository.save(like);

        long likesCount = commentLikeRepository.countByCommentId(commentId);

        return toDto(comment, likesCount);
    }

    @Override
    public void deleteLike(Long userId, Long commentId) {
        CommentLike like = commentLikeRepository
                .findByUserIdAndCommentId(userId, commentId)
                .orElseThrow(() -> new NotFoundException("Like not found"));

        commentLikeRepository.delete(like);
    }

    private List<CommentDto> toDtos(List<Comment> comments,
                                    Map<Long, UserShortDto> knownUsers,
                                    Map<Long, EventShortDto> knownEvents) {
        if (comments.isEmpty()) {
            return List.of();
        }

        List<Long> ids = comments.stream()
                .map(Comment::getId)
                .toList();

        Map<Long, Long> likesMap = commentLikeRepository.countLikesForComments(ids)
                .stream()
                .collect(Collectors.toMap(
                        r -> (Long) r[0],
                        r -> (Long) r[1]
                ));

        Map<Long, UserShortDto> users = knownUsers != null
                ? knownUsers
                : getUserShorts(comments.stream().map(Comment::getAuthorId).toList());
        Map<Long, EventShortDto> events = knownEvents != null
                ? knownEvents
                : getEventShorts(comments.stream().map(Comment::getEventId).toList());

        return comments.stream()
                .map(comment -> CommentMapper.toCommentDto(
                        comment,
                        users.getOrDefault(comment.getAuthorId(), userStub(comment.getAuthorId())),
                        events.getOrDefault(comment.getEventId(), eventStub(comment.getEventId())),
                        likesMap.getOrDefault(comment.getId(), 0L)
                ))
                .toList();
    }

    private CommentDto toDto(Comment comment, long likesCount) {
        return CommentMapper.toCommentDto(
                comment,
                getUserShorts(List.of(comment.getAuthorId())).getOrDefault(comment.getAuthorId(), userStub(comment.getAuthorId())),
                getEventShorts(List.of(comment.getEventId())).getOrDefault(comment.getEventId(), eventStub(comment.getEventId())),
                likesCount
        );
    }

    private UserDto requireUser(Long userId) {
        try {
            return userClient.getUser(userId);
        } catch (FeignException.NotFound e) {
            throw new NotFoundException("User with id=" + userId + " was not found");
        } catch (FeignException e) {
            throw new ConflictException("User service is unavailable");
        }
    }

    private EventParticipationDto requireEvent(Long eventId) {
        try {
            return eventsClient.getParticipation(eventId);
        } catch (FeignException.NotFound e) {
            throw new NotFoundException("Event with id=" + eventId + " was not found");
        } catch (FeignException e) {
            throw new ConflictException("Events service is unavailable");
        }
    }

    private EventShortDto requireEventShort(Long eventId) {
        try {
            return eventsClient.getEventShort(eventId);
        } catch (FeignException.NotFound e) {
            throw new NotFoundException("Event with id=" + eventId + " was not found");
        } catch (FeignException e) {
            throw new ConflictException("Events service is unavailable");
        }
    }

    private Map<Long, UserShortDto> getUserShorts(Collection<Long> userIds) {
        List<Long> ids = userIds.stream().distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            return userClient.getUsers(ids).stream()
                    .collect(Collectors.toMap(UserShortDto::getId, Function.identity()));
        } catch (Exception e) {
            log.warn("Failed to fetch comment authors {}: {}", ids, e.getMessage());
            return ids.stream().collect(Collectors.toMap(Function.identity(), this::userStub));
        }
    }

    private Map<Long, EventShortDto> getEventShorts(Collection<Long> eventIds) {
        List<Long> ids = eventIds.stream().distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            return eventsClient.getEventsShort(ids).stream()
                    .collect(Collectors.toMap(EventShortDto::getId, Function.identity()));
        } catch (Exception e) {
            log.warn("Failed to fetch comment events {}: {}", ids, e.getMessage());
            return ids.stream().collect(Collectors.toMap(Function.identity(), this::eventStub));
        }
    }

    private UserShortDto toShort(UserDto user) {
        UserShortDto dto = new UserShortDto();
        dto.setId(user.getId());
        dto.setName(user.getName());
        return dto;
    }

    private UserShortDto userStub(Long userId) {
        UserShortDto user = new UserShortDto();
        user.setId(userId);
        user.setName("");
        return user;
    }

    private EventShortDto eventStub(Long eventId) {
        EventShortDto event = new EventShortDto();
        event.setId(eventId);
        event.setConfirmedRequests(0);
        event.setRating(0.0);
        return event;
    }

    private Comment checkAndGetComment(Long commentId) {
        return commentRepository.findById(commentId).orElseThrow(() ->
                new NotFoundException("Comment with id=" + commentId + " was not found"));
    }
}
