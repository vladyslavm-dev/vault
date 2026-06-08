package dev.vladyslavm.vault.repository;

import dev.vladyslavm.vault.model.Notification;
import dev.vladyslavm.vault.model.enums.NotificationType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    @Query("""
            SELECT n FROM Notification n
            WHERE n.userId = :userId
              AND n.workspaceId = :workspaceId
            ORDER BY n.createdAt DESC, n.id DESC
            """)
    List<Notification> findByUserIdAndWorkspaceIdOrderByCreatedAtDesc(@Param("userId") UUID userId,
                                                                       @Param("workspaceId") String workspaceId);

    @Query("""
            SELECT COUNT(n) FROM Notification n
            WHERE n.userId = :userId
              AND n.workspaceId = :workspaceId
              AND n.read = false
            """)
    long countUnreadByUserIdAndWorkspaceId(@Param("userId") UUID userId,
                                           @Param("workspaceId") String workspaceId);

    boolean existsByUserIdAndWorkspaceIdAndTypeAndReferenceId(UUID userId,
                                                              String workspaceId,
                                                              NotificationType type,
                                                              UUID referenceId);

    void deleteByWorkspaceId(String workspaceId);
}
