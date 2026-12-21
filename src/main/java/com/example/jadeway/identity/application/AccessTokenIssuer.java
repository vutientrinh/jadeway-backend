package com.example.jadeway.identity.application;

import com.example.jadeway.customer.domain.UserEntity;

public interface AccessTokenIssuer {
  String issue(UserEntity user);
}
