package com.stocktracker.screener;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface PaperTradeRepository extends JpaRepository<PaperTrade, Long> {

    boolean existsByUniverseAndHorizonAndInstrumentKeyAndSignalDay(IndexUniverse universe, Horizon horizon,
                                                                   String instrumentKey, LocalDate signalDay);

    boolean existsByUniverseAndHorizonAndInstrumentKeyAndStatusIn(IndexUniverse universe, Horizon horizon,
                                                                  String instrumentKey,
                                                                  Collection<PaperTrade.Status> statuses);

    List<PaperTrade> findByStatusIn(Collection<PaperTrade.Status> statuses);

    List<PaperTrade> findAllByOrderBySignalDayDescIdDesc();
}
