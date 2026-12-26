package com.ako.dbuff.config;

import com.ako.dbuff.service.constant.ConstantFetcherService;
import com.ako.dbuff.service.constant.ConstantsManagers;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.cache.annotation.Cacheable;

import static org.assertj.core.api.Assertions.assertThat;

class CacheConfigTest {

  @Test
  void everyCacheNameInUseIsRegistered() {
    List<String> used =
        Stream.of(ConstantsManagers.class, ConstantFetcherService.class)
            .flatMap(type -> Arrays.stream(type.getDeclaredMethods()))
            .map(method -> method.getAnnotation(Cacheable.class))
            .filter(cacheable -> cacheable != null)
            .flatMap(
                cacheable ->
                    Stream.concat(
                        Arrays.stream(cacheable.value()), Arrays.stream(cacheable.cacheNames())))
            .toList();

    assertThat(used).isNotEmpty();
    assertThat(new CacheConfig().cacheManager().getCacheNames()).containsAll(used);
  }
}
