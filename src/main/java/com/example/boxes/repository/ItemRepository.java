package com.example.boxes.repository;

import com.example.boxes.model.Item;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ItemRepository extends JpaRepository<Item, Long> {

    /** Items of one box, in the order they were loaded. */
    Page<Item> findByBoxIdOrderByIdAsc(Long boxId, Pageable pageable);
}
