package com.viratech.services;

import com.viratech.dispatch.NotificationDispatcher;
import com.viratech.dtos.*;
import com.viratech.enums.NotificationStatus;
import com.viratech.exceptions.ResourceNotFoundException;
import com.viratech.mappers.OrderMapper;
import com.viratech.models.NotificationTask;
import com.viratech.models.Order;
import com.viratech.repositories.NotificationTaskRepository;
import com.viratech.repositories.OrderRepository;
import com.viratech.specification.OrderSpecifications;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;


@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderCreationService orderCreationService;
    private final NotificationDispatcher notificationDispatcher;
    private final OrderRepository orderRepository;
    private final NotificationTaskRepository notificationTaskRepository;
    private final OrderMapper mapper;
    final Logger log = LoggerFactory.getLogger(OrderService.class);

    public OrderResponse createOrder(CreateOrderRequest request){

        log.info("Starting creation order");

        OrderCreationResult result = orderCreationService.createOrder(request);

        notificationDispatcher.dispatch(result.notificationTaskId());

        return result.order();
    }

    @Transactional(readOnly = true)
    public OrderResponse findOrderById(Long id){

        Order order = orderRepository.findById(id)
                .orElseThrow(()-> new ResourceNotFoundException("Resource not found"));

        return mapper.createOrderResponseDto(order);
    }

    @Transactional(readOnly = true)
    public Page<OrderResponse> findOrders(
            String customerName,
            Pageable pageable
    ){
        return orderRepository.findAll(OrderSpecifications.customerNameContains(customerName),pageable)
                .map(mapper::createOrderResponseDto);
    }

    @Transactional(readOnly = true)
    public Page<OrderSummaryResponse> findOrdersWithNotificationStatus(
            NotificationStatus notificationStatus,
            Pageable pageable
    ) {
        Page<Order> orders = orderRepository.findAll(
                OrderSpecifications.hasNotificationStatus(notificationStatus),
                pageable
        );

        List<Long> orderIds = orders.getContent()
                .stream()
                .map(Order::getId)
                .toList();

        Map<Long, NotificationTask> tasksByOrderId =
                orderIds.isEmpty()
                        ? Map.of()
                        : notificationTaskRepository.findByOrderIdIn(orderIds)
                        .stream()
                        .collect(Collectors.toMap(
                                NotificationTask::getOrderId,
                                Function.identity()
                        ));

        return orders.map(order -> {
            NotificationTask task = tasksByOrderId.get(order.getId());

            NotificationSummaryResponse notification = task == null
                    ? null
                    : new NotificationSummaryResponse(
                    task.getId(),
                    task.getStatus(),
                    task.getAttempts(),
                    task.getStartedAt(),
                    task.getCompletedAt(),
                    task.getLastError()
            );

            return new OrderSummaryResponse(
                    order.getId(),
                    order.getCustomerName(),
                    order.getCustomerEmail(),
                    order.getTotalAmount(),
                    order.getCreatedAt(),
                    notification
            );
        });
    }
}
