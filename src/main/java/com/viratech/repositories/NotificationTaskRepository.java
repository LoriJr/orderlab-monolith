package com.viratech.repositories;

import com.viratech.models.NotificationTask;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface NotificationTaskRepository extends JpaRepository<NotificationTask, Long> {

    List<NotificationTask> findByOrderIdIn(Collection<Long> orderIds);
    Optional<NotificationTask> findByOrderId(Long orderId);
}
