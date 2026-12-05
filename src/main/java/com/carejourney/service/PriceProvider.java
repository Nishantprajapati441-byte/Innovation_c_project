package com.carejourney.service;

import com.carejourney.dto.HospitalPrice;

import java.util.List;

/**
 * Abstraction for loading hospital treatment prices so public pages do not depend
 * on database repositories directly and can swap in a partner-hospital API later.
 */
public interface PriceProvider {

    List<HospitalPrice> fetchPrices();
}
