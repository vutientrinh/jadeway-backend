package com.example.jadeway.product.infrastructure.repository;

import com.example.jadeway.product.application.ProductRepository;
import com.example.jadeway.product.domain.ProductEntity;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JpaProductRepository implements ProductRepository {
  private final JpaDataProductRepository jpaDataProductRepository;

  @Override
  public Optional<ProductEntity> findById(Long productId) {
    return jpaDataProductRepository.findActiveById(productId);
  }

  @Override
  public List<ProductEntity> findAll() {
    return jpaDataProductRepository.findAllActive();
  }

  @Override
  public ProductEntity save(ProductEntity product) {
    return jpaDataProductRepository.save(product);
  }
}
