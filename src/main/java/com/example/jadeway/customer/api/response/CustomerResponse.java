package com.example.jadeway.customer.api.response;

public record CustomerResponse(
    Long id, String firstName, String lastName, String email, String phoneNumber) {}
