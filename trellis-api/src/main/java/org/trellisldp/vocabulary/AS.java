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
 * RDF Terms from the W3C Activity Streams Vocabulary.
 *
 * @see <a href="https://www.w3.org/TR/activitystreams-vocabulary/">Activity Streams Vocabulary</a>
 *
 * @author acoburn
 */
public final class AS {

    /* Namespace */
    private static final String URI = "https://www.w3.org/ns/activitystreams#";

    /* Classes */
    public static final Node Accept = createURI(getNamespace() + "Accept");
    public static final Node Activity = createURI(getNamespace() + "Activity");
    public static final Node IntransitiveActivity = createURI(getNamespace() + "IntransitiveActivity");
    public static final Node Add = createURI(getNamespace() + "Add");
    public static final Node Announce = createURI(getNamespace() + "Announce");
    public static final Node Application = createURI(getNamespace() + "Application");
    public static final Node Arrive = createURI(getNamespace() + "Arrive");
    public static final Node Article = createURI(getNamespace() + "Article");
    public static final Node Audio = createURI(getNamespace() + "Audio");
    public static final Node Block = createURI(getNamespace() + "Block");
    public static final Node Collection = createURI(getNamespace() + "Collection");
    public static final Node CollectionPage = createURI(getNamespace() + "CollectionPage");
    public static final Node Relationship = createURI(getNamespace() + "Relationship");
    public static final Node Create = createURI(getNamespace() + "Create");
    public static final Node Delete = createURI(getNamespace() + "Delete");
    public static final Node Dislike = createURI(getNamespace() + "Dislike");
    public static final Node Document = createURI(getNamespace() + "Document");
    public static final Node Event = createURI(getNamespace() + "Event");
    public static final Node Follow = createURI(getNamespace() + "Follow");
    public static final Node Flag = createURI(getNamespace() + "Flag");
    public static final Node Group = createURI(getNamespace() + "Group");
    public static final Node Ignore = createURI(getNamespace() + "Ignore");
    public static final Node Image = createURI(getNamespace() + "Image");
    public static final Node Invite = createURI(getNamespace() + "Invite");
    public static final Node Join = createURI(getNamespace() + "Join");
    public static final Node Leave = createURI(getNamespace() + "Leave");
    public static final Node Like = createURI(getNamespace() + "Like");
    public static final Node Link = createURI(getNamespace() + "Link");
    public static final Node Mention = createURI(getNamespace() + "Mention");
    public static final Node Note = createURI(getNamespace() + "Note");
    public static final Node Object = createURI(getNamespace() + "Object");
    public static final Node Offer = createURI(getNamespace() + "Offer");
    public static final Node OrderedCollection = createURI(getNamespace() + "OrderedCollection");
    public static final Node OrderedCollectionPage = createURI(getNamespace() + "OrderedCollectionPage");
    public static final Node Organization = createURI(getNamespace() + "Organization");
    public static final Node Page = createURI(getNamespace() + "Page");
    public static final Node Person = createURI(getNamespace() + "Person");
    public static final Node Place = createURI(getNamespace() + "Place");
    public static final Node Profile = createURI(getNamespace() + "Profile");
    public static final Node Question = createURI(getNamespace() + "Question");
    public static final Node Reject = createURI(getNamespace() + "Reject");
    public static final Node Remove = createURI(getNamespace() + "Remove");
    public static final Node Service = createURI(getNamespace() + "Service");
    public static final Node TentativeAccept = createURI(getNamespace() + "TentativeAccept");
    public static final Node TentativeReject = createURI(getNamespace() + "TentativeReject");
    public static final Node Tombstone = createURI(getNamespace() + "Tombstone");
    public static final Node Undo = createURI(getNamespace() + "Undo");
    public static final Node Update = createURI(getNamespace() + "Update");
    public static final Node Video = createURI(getNamespace() + "Video");
    public static final Node View = createURI(getNamespace() + "View");
    public static final Node Listen = createURI(getNamespace() + "Listen");
    public static final Node Read = createURI(getNamespace() + "Read");
    public static final Node Move = createURI(getNamespace() + "Move");
    public static final Node Travel = createURI(getNamespace() + "Travel");
    public static final Node IsFollowing = createURI(getNamespace() + "IsFollowing");
    public static final Node IsFollowedBy = createURI(getNamespace() + "IsFollowedBy");
    public static final Node IsContact = createURI(getNamespace() + "IsContact");
    public static final Node IsMember = createURI(getNamespace() + "IsMember");

    /* Properties */
    public static final Node subject = createURI(getNamespace() + "subject");
    public static final Node relationship = createURI(getNamespace() + "relationship");
    public static final Node actor = createURI(getNamespace() + "actor");
    public static final Node attributedTo = createURI(getNamespace() + "attributedTo");
    public static final Node attachment = createURI(getNamespace() + "attachment");
    public static final Node attachments = createURI(getNamespace() + "attachments");
    public static final Node author = createURI(getNamespace() + "author");
    public static final Node bcc = createURI(getNamespace() + "bcc");
    public static final Node bto = createURI(getNamespace() + "bto");
    public static final Node cc = createURI(getNamespace() + "cc");
    public static final Node context = createURI(getNamespace() + "context");
    public static final Node current = createURI(getNamespace() + "current");
    public static final Node first = createURI(getNamespace() + "first");
    public static final Node generator = createURI(getNamespace() + "generator");
    public static final Node icon = createURI(getNamespace() + "icon");
    public static final Node image = createURI(getNamespace() + "image");
    public static final Node inReplyTo = createURI(getNamespace() + "inReplyTo");
    public static final Node items = createURI(getNamespace() + "items");
    public static final Node instrument = createURI(getNamespace() + "instrument");
    public static final Node last = createURI(getNamespace() + "last");
    public static final Node location = createURI(getNamespace() + "location");
    public static final Node next = createURI(getNamespace() + "next");
    public static final Node object = createURI(getNamespace() + "object");
    public static final Node oneOf = createURI(getNamespace() + "oneOf");
    public static final Node anyOf = createURI(getNamespace() + "anyOf");
    public static final Node closed = createURI(getNamespace() + "closed");
    public static final Node origin = createURI(getNamespace() + "origin");
    public static final Node accuracy = createURI(getNamespace() + "accuracy");
    public static final Node prev = createURI(getNamespace() + "prev");
    public static final Node preview = createURI(getNamespace() + "preview");
    public static final Node provider = createURI(getNamespace() + "provider");
    public static final Node replies = createURI(getNamespace() + "replies");
    public static final Node result = createURI(getNamespace() + "result");
    public static final Node audience = createURI(getNamespace() + "audience");
    public static final Node partOf = createURI(getNamespace() + "partOf");
    public static final Node tag = createURI(getNamespace() + "tag");
    public static final Node target = createURI(getNamespace() + "target");
    public static final Node to = createURI(getNamespace() + "to");
    public static final Node url = createURI(getNamespace() + "url");
    public static final Node altitude = createURI(getNamespace() + "altitude");
    public static final Node content = createURI(getNamespace() + "content");
    public static final Node name = createURI(getNamespace() + "name");
    public static final Node downStreamDuplicates = createURI(getNamespace() + "downStreamDuplicates");
    public static final Node duration = createURI(getNamespace() + "duration");
    public static final Node endTime = createURI(getNamespace() + "endTime");
    public static final Node height = createURI(getNamespace() + "height");
    public static final Node href = createURI(getNamespace() + "href");
    public static final Node hreflang = createURI(getNamespace() + "hreflang");
    public static final Node latitude = createURI(getNamespace() + "latitude");
    public static final Node longitude = createURI(getNamespace() + "longitude");
    public static final Node mediaType = createURI(getNamespace() + "mediaType");
    public static final Node published = createURI(getNamespace() + "published");
    public static final Node radius = createURI(getNamespace() + "radius");
    public static final Node rating = createURI(getNamespace() + "rating");
    public static final Node rel = createURI(getNamespace() + "rel");
    public static final Node startIndex = createURI(getNamespace() + "startIndex");
    public static final Node startTime = createURI(getNamespace() + "startTime");
    public static final Node summary = createURI(getNamespace() + "summary");
    public static final Node totalItems = createURI(getNamespace() + "totalItems");
    public static final Node units = createURI(getNamespace() + "units");
    public static final Node updated = createURI(getNamespace() + "updated");
    public static final Node upstreamDuplicates = createURI(getNamespace() + "upstreamDuplicates");
    public static final Node verb = createURI(getNamespace() + "verb");
    public static final Node width = createURI(getNamespace() + "width");
    public static final Node describes = createURI(getNamespace() + "describes");
    public static final Node formerType = createURI(getNamespace() + "formerType");
    public static final Node deleted = createURI(getNamespace() + "deleted");
    public static final Node outbox = createURI(getNamespace() + "outbox");
    public static final Node following = createURI(getNamespace() + "following");
    public static final Node followers = createURI(getNamespace() + "followers");
    public static final Node streams = createURI(getNamespace() + "streams");
    public static final Node preferredUsername = createURI(getNamespace() + "preferredUsername");
    public static final Node endpoints = createURI(getNamespace() + "endpoints");
    public static final Node uploadMedia = createURI(getNamespace() + "uploadMedia");
    public static final Node proxyUrl = createURI(getNamespace() + "proxyUrl");
    public static final Node oauthClientAuthorize = createURI(getNamespace() + "oauthClientAuthorize");
    public static final Node provideClientKey = createURI(getNamespace() + "provideClientKey");
    public static final Node authorizeClientKey = createURI(getNamespace() + "authorizeClientKey");
    public static final Node source = createURI(getNamespace() + "source");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private AS() {
        // prevent instantiation
    }
}
