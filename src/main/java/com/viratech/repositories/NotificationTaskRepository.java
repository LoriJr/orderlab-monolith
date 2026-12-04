package com.viratech.repositories;

import com.viratech.models.NotificationTask;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface NotificationTaskRepository extends JpaRepository<NotificationTask, Long> {

    List<NotificationTask> findByOrderIdIn(Collection<Long> orderIds);
}
