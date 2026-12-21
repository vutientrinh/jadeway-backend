package com.example.jadeway.shared.application;

public class ConflictException extends RuntimeException {
  public ConflictException(String message) {
    super(message);
  }
}
