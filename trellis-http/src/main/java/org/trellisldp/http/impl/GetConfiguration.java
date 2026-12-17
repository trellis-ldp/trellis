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
package org.trellisldp.http.impl;

/**
 * Configuration for the GetHandler.
 *
 * @param memento whether this resource is a memento
 * @param weakEtags whether to use weak ETags
 * @param mementoDates whether to use memento date parameters
 * @param jsonLdProfile the default JSON-LD profile
 * @param baseUrl the configured baseURL
 */
public record GetConfiguration(boolean memento, boolean weakEtags, boolean mementoDates, String jsonLdProfile,
        String baseUrl) {
}
