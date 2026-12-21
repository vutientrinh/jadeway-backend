package com.example.jadeway.shared.application;

public class LoginLockedException extends RuntimeException {
  public LoginLockedException(String message) {
    super(message);
  }
}
