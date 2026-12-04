package com.turfmanagement.shop;

import com.turfmanagement.config.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class EquipmentService {

    private final EquipmentRepository equipment;

    public EquipmentService(EquipmentRepository equipment) {
        this.equipment = equipment;
    }

    /** Cached; OrderService evicts it whenever stock changes. */
    @Cacheable(CacheConfig.EQUIPMENT)
    public List<EquipmentResponse> listAll() {
        return equipment.findAllByOrderByIdAsc().stream().map(EquipmentResponse::from).toList();
    }
}
