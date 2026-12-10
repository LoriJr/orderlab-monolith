package com.viratech.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

public record CreateOrderRequest(

        @NotBlank(message = "O nome do cliente é obrigatório")
        @Size(max = 50)
        String customerName,

        @NotBlank(message = "O e-mail é obrigatório")
        @Size(max = 254)
        @Email(message = "Formato de e-mail inválido")
        String customerEmail,

        @NotEmpty(message = "A lista de pedidos está vazia")
        List<@NotNull @Valid OrderItemRequest> items
) {}
