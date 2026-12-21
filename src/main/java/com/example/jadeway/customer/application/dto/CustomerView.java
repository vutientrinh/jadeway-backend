package com.example.jadeway.customer.application.dto;

import com.example.jadeway.customer.domain.UserEntity;

public record CustomerView(
    Long id, String firstName, String lastName, String email, String phoneNumber) {

  public static CustomerView from(UserEntity customer) {
    return new CustomerView(
        customer.getId(),
        customer.getFirstName(),
        customer.getLastName(),
        customer.getEmail(),
        customer.getPhoneNumber());
  }
}
