package com.viratech.services;

import com.viratech.dtos.CreateOrderRequest;
import com.viratech.dtos.OrderCreationResult;
import com.viratech.dtos.OrderResponse;
import com.viratech.mappers.OrderMapper;
import com.viratech.models.Order;
import com.viratech.repositories.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;



@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderCreationService orderCreationService;
    private final NotificationService notificationService;
    private final OrderRepository orderRepository;
    private final OrderMapper mapper;
    final Logger log = LoggerFactory.getLogger(OrderService.class);

    public OrderResponse createOrder(CreateOrderRequest request){

        log.info("Starting creation order");

        OrderCreationResult result = orderCreationService.createOrder(request);

        notificationService.process(result.notificationTaskId());

        return result.order();
    }

    @Transactional(readOnly = true)
    public OrderResponse findOrderById(Long id){

        Order order = orderRepository.findById(id)
                .orElseThrow(()-> new RuntimeException("Resource not found"));

        return mapper.createOrderResponseDto(order);
    }

    @Transactional(readOnly = true)
    public Page<OrderResponse> findOrders(Pageable pageable){
        return orderRepository.findAll(pageable)
                .map(mapper::createOrderResponseDto);
    }
}
