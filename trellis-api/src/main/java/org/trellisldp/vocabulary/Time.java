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
package org.trellisldp.vocabulary;

import static org.apache.jena.graph.NodeFactory.createURI;

import org.apache.jena.graph.Node;

/**
 * RDF Terms from the W3C OWL-Time Vocabulary.
 *
 * @see <a href="https://www.w3.org/TR/owl-time/">OWL-Time Ontology</a>
 *
 * @author acoburn
 */
public final class Time {

    /* Namespace */
    private static final String URI = "http://www.w3.org/2006/time#";

    /* Classes */
    public static final Node DateTimeDescription = createURI(getNamespace() + "DateTimeDescription");
    public static final Node DateTimeInterval = createURI(getNamespace() + "DateTimeInterval");
    public static final Node DayOfWeek = createURI(getNamespace() + "DayOfWeek");
    public static final Node Duration = createURI(getNamespace() + "Duration");
    public static final Node DurationDescription = createURI(getNamespace() + "DurationDescription");
    public static final Node GeneralDateTimeDescription = createURI(getNamespace() + "GeneralDateTimeDescription");
    public static final Node GeneralDurationDescription = createURI(getNamespace() + "GeneralDurationDescription");
    public static final Node Instant = createURI(getNamespace() + "Instant");
    public static final Node Interval = createURI(getNamespace() + "Interval");
    public static final Node MonthOfYear = createURI(getNamespace() + "MonthOfYear");
    public static final Node ProperInterval = createURI(getNamespace() + "ProperInterval");
    public static final Node TRS = createURI(getNamespace() + "TRS");
    public static final Node TemporalDuration = createURI(getNamespace() + "TemporalDuration");
    public static final Node TemporalEntity = createURI(getNamespace() + "TemporalEntity");
    public static final Node TemporalPosition = createURI(getNamespace() + "TemporalPosition");
    public static final Node TemporalUnit = createURI(getNamespace() + "TemporalUnit");
    public static final Node TimePosition = createURI(getNamespace() + "TimePosition");
    public static final Node TimeZone = createURI(getNamespace() + "TimeZone");

    /* Object Properties */
    public static final Node after = createURI(getNamespace() + "after");
    public static final Node before = createURI(getNamespace() + "before");
    public static final Node dayOfWeek = createURI(getNamespace() + "dayOfWeek");
    public static final Node hasBeginning = createURI(getNamespace() + "hasBeginning");
    public static final Node hasDateTimeDescription = createURI(getNamespace() + "hasDateTimeDescription");
    public static final Node hasDuration = createURI(getNamespace() + "hasDuration");
    public static final Node hasDurationDescription = createURI(getNamespace() + "hasDurationDescription");
    public static final Node hasEnd = createURI(getNamespace() + "hasEnd");
    public static final Node hasTRS = createURI(getNamespace() + "hasTRS");
    public static final Node hasTemporalDuration = createURI(getNamespace() + "hasTemporalDuration");
    public static final Node hasTime = createURI(getNamespace() + "hasTime");
    public static final Node inDateTime = createURI(getNamespace() + "inDateTime");
    public static final Node inTemporalPosition = createURI(getNamespace() + "inTemporalPosition");
    public static final Node inTimePosition = createURI(getNamespace() + "inTimePosition");
    public static final Node inside = createURI(getNamespace() + "inside");
    public static final Node intervalAfter = createURI(getNamespace() + "intervalAfter");
    public static final Node intervalBefore = createURI(getNamespace() + "intervalBefore");
    public static final Node intervalContains = createURI(getNamespace() + "intervalContains");
    public static final Node intervalDisjoint = createURI(getNamespace() + "intervalDisjoint");
    public static final Node intervalDuring = createURI(getNamespace() + "intervalDuring");
    public static final Node intervalEquals = createURI(getNamespace() + "intervalEquals");
    public static final Node intervalFinishedBy = createURI(getNamespace() + "intervalFinishedBy");
    public static final Node intervalFinishes = createURI(getNamespace() + "intervalFinishes");
    public static final Node intervalIn = createURI(getNamespace() + "intervalIn");
    public static final Node intervalMeets = createURI(getNamespace() + "intervalMeets");
    public static final Node intervalMetBy = createURI(getNamespace() + "intervalMetBy");
    public static final Node intervalOverlappedBy = createURI(getNamespace() + "intervalOverlappedBy");
    public static final Node intervalOverlaps = createURI(getNamespace() + "intervalOverlaps");
    public static final Node intervalStartedBy = createURI(getNamespace() + "intervalStartedBy");
    public static final Node intervalStarts = createURI(getNamespace() + "intervalStarts");
    public static final Node monthOfYear = createURI(getNamespace() + "monthOfYear");
    public static final Node timeZone = createURI(getNamespace() + "timeZone");
    public static final Node unitType = createURI(getNamespace() + "unitType");

    /* Datatype Properties */
    public static final Node day = createURI(getNamespace() + "day");
    public static final Node dayOfYear = createURI(getNamespace() + "dayOfYear");
    public static final Node days = createURI(getNamespace() + "days");
    public static final Node hasXSDDuration = createURI(getNamespace() + "hasXSDDuration");
    public static final Node hour = createURI(getNamespace() + "hour");
    public static final Node hours = createURI(getNamespace() + "hours");
    public static final Node week = createURI(getNamespace() + "week");
    public static final Node weeks = createURI(getNamespace() + "weeks");
    public static final Node year = createURI(getNamespace() + "year");
    public static final Node years = createURI(getNamespace() + "years");
    public static final Node inXSDDate = createURI(getNamespace() + "inXSDDate");
    public static final Node inXSDDateTimeStamp = createURI(getNamespace() + "inXSDDateTimeStamp");
    public static final Node inXSDgYear = createURI(getNamespace() + "inXSDgYear");
    public static final Node inXSDgYearMonth = createURI(getNamespace() + "inXSDgYearMonth");
    public static final Node minute = createURI(getNamespace() + "minute");
    public static final Node minutes = createURI(getNamespace() + "minutes");
    public static final Node month = createURI(getNamespace() + "month");
    public static final Node months = createURI(getNamespace() + "months");
    public static final Node nominalPosition = createURI(getNamespace() + "nominalPosition");
    public static final Node numericDuration = createURI(getNamespace() + "numericDuration");
    public static final Node numericPosition = createURI(getNamespace() + "numericPosition");
    public static final Node second = createURI(getNamespace() + "second");
    public static final Node seconds = createURI(getNamespace() + "seconds");

    /* Datatypes */
    public static final Node generalDay = createURI(getNamespace() + "generalDay");
    public static final Node generalMonth = createURI(getNamespace() + "generalMonth");
    public static final Node generalYear = createURI(getNamespace() + "generalYear");

    /* Individuals */
    public static final Node unitDay = createURI(getNamespace() + "unitDay");
    public static final Node unitHour = createURI(getNamespace() + "unitHour");
    public static final Node unitMinute = createURI(getNamespace() + "unitMinute");
    public static final Node unitMonth = createURI(getNamespace() + "unitMonth");
    public static final Node unitSecond = createURI(getNamespace() + "unitSecond");
    public static final Node unitWeek = createURI(getNamespace() + "unitWeek");
    public static final Node unitYear = createURI(getNamespace() + "unitYear");
    public static final Node Friday = createURI(getNamespace() + "Friday");
    public static final Node Monday = createURI(getNamespace() + "Monday");
    public static final Node Saturday = createURI(getNamespace() + "Saturday");
    public static final Node Sunday = createURI(getNamespace() + "Sunday");
    public static final Node Thursday = createURI(getNamespace() + "Thursday");
    public static final Node Tuesday = createURI(getNamespace() + "Tuesday");
    public static final Node Wednesday = createURI(getNamespace() + "Wednesday");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private Time() {
        // prevent instantiation
    }
}
