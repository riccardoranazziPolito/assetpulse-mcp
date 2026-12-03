package com.assetpulse.asset.repository;

import com.assetpulse.asset.entity.Holding;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HoldingRepository extends JpaRepository<Holding, Long> {

    Optional<Holding> findBySymbol(String symbol);

    List<Holding> findAllByOrderBySymbolAsc();
}
