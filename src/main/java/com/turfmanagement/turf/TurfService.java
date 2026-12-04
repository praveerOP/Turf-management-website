package com.turfmanagement.turf;

import com.turfmanagement.common.NotFoundException;
import com.turfmanagement.config.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class TurfService {

    private final TurfRepository turfs;

    public TurfService(TurfRepository turfs) {
        this.turfs = turfs;
    }

    @Cacheable(CacheConfig.TURFS)
    public List<TurfResponse> listActive() {
        return turfs.findByActiveTrueOrderById().stream().map(TurfResponse::from).toList();
    }

    public Turf getActive(long id) {
        return turfs.findById(id)
                .filter(Turf::isActive)
                .orElseThrow(() -> new NotFoundException("Turf " + id + " not found"));
    }
}
