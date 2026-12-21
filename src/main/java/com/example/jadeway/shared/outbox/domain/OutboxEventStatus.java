package com.example.jadeway.shared.outbox.domain;

public enum OutboxEventStatus {
  PENDING,
  IN_PROGRESS,
  PUBLISHED,
  FAILED
}
