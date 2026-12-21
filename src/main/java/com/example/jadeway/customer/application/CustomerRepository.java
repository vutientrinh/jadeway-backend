package com.example.jadeway.customer.application;

import com.example.jadeway.customer.domain.UserEntity;
import java.util.List;
import java.util.Optional;

public interface CustomerRepository {
  Optional<UserEntity> findById(Long id);

  List<UserEntity> findAll();

  boolean existsByEmailAndIdNot(String email, Long id);

  boolean existsByEmail(String email);

  UserEntity save(UserEntity customer);

  Optional<UserEntity> findByPhoneNumber(String phoneNumber);

  Optional<UserEntity> findByEmail(String email);

  boolean existsByPhoneNumber(String phoneNumber);
}
