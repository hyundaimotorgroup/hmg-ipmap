package com.hmg.ipmap.cache;

import com.hmg.ipmap.cache.dto.IpSpanCacheDto;

public interface CacheService {
    IpSpanCacheDto findIpLocation(String ip);
}
