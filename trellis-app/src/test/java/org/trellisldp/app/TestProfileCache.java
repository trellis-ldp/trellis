/*
 * Copyright (c) Aaron Coburn and individual contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.trellisldp.app;

import java.util.function.Function;

import org.trellisldp.api.CacheService;
import org.trellisldp.api.CacheService.TrellisProfileCache;

/**
 * A pass-through profile cache.
 */
@TrellisProfileCache
class TestProfileCache implements CacheService<String, String> {

    @Override
    public String get(final String key, final Function<String, String> mappingFunction) {
        return mappingFunction.apply(key);
    }
}
