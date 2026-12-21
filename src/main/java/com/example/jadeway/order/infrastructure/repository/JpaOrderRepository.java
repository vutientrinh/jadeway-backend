package com.example.jadeway.order.infrastructure.repository;

import com.example.jadeway.order.application.OrderRepository;
import com.example.jadeway.order.domain.OrderEntity;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JpaOrderRepository implements OrderRepository {
  private final JpaDataOrderRepository jpaDataOrderRepository;

  @Override
  public OrderEntity save(OrderEntity orderEntity) {
    return jpaDataOrderRepository.save(orderEntity);
  }

  @Override
  public Optional<OrderEntity> findById(Long id) {
    return jpaDataOrderRepository.findActiveByIdWithDetails(id);
  }

  @Override
  public List<OrderEntity> findAll() {
    return jpaDataOrderRepository.findAllActiveWithDetails();
  }
}
