package com.viratech.controllers;

import com.viratech.dtos.*;
import com.viratech.enums.NotificationStatus;
import com.viratech.services.NotificationTaskService;
import com.viratech.services.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final NotificationTaskService notificationTaskService;

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(
            @Valid
            @RequestBody CreateOrderRequest request){
        OrderResponse response = orderService.createOrder(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderResponse>find(@PathVariable Long id){
        OrderResponse response = orderService.findOrderById(id);
        return ResponseEntity.ok().body(response);
    }

    @GetMapping
    public ResponseEntity<PageResponse<OrderResponse>> findOrders(
            @RequestParam(required = false) String customerName,
            @PageableDefault(size = 20, sort = "id") Pageable pageable
    ) {
        Page<OrderResponse> page =
                orderService.findOrders(customerName, pageable);

        return ResponseEntity.ok(new PageResponse<>(
                page.getContent(),
                page.getNumberOfElements(),
                page.getTotalElements(),
                page.getTotalPages()
        ));
    }

    @GetMapping("/notification-status")
    public ResponseEntity<PageResponse<OrderSummaryResponse>>findOrders(
            @RequestParam(required = false)
            NotificationStatus notificationStatus,

            @PageableDefault(
                    page=0,
                    size=20,
                    sort = "id",
                    direction = Sort.Direction.ASC
            )Pageable pageable
            ){

        Page<OrderSummaryResponse> page = orderService.findOrdersWithNotificationStatus(notificationStatus, pageable);

        return ResponseEntity.ok(new PageResponse<>(
                page.getContent(),
                page.getNumberOfElements(),
                page.getTotalElements(),
                page.getTotalPages()
        ));
    }

    @GetMapping("/{id}/notification")
    public ResponseEntity<NotificationTaskResponse> findNotification(
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(
                notificationTaskService.findByOrderId(id)
        );
    }

}
