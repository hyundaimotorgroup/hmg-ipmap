package com.hmg.ipmap.cache.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.univocity.parsers.annotations.Parsed;
import lombok.Data;

@Data
public class IpSpanCacheDto {

    private long id;

    private long ipLower;

    @Parsed(index = 0)
    private long ipUpper;

    @Parsed(index = 1)
    private long ipMappingId;

    @Parsed(index = 2)
    private long createdAt;

    @Parsed(index = 3)
    private Long validPeriod;

    @JsonIgnore private IpMappingCacheDto ipMappingDto;
}
