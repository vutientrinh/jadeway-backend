package com.example.jadeway.order.application.command;

public record CreateOrderItemCommand(Long productId, Long quantity) {}
