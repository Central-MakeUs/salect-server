package com.salect.product.service;

import java.time.LocalDate;

/** 운영진이 어느 날(한국) 관측한 것으로 등록했다가 고친 판매가. */
record CorrectedPrice(Long productId, int previousSalePrice, int salePrice, LocalDate observedOn) {}
