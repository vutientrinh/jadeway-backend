package com.example.jadeway.product.application;

import com.example.jadeway.product.domain.ProductEntity;
import java.util.List;
import java.util.Optional;

public interface ProductRepository {
  List<ProductEntity> findAll();

  Optional<ProductEntity> findById(Long id);

  ProductEntity save(ProductEntity product);
}
