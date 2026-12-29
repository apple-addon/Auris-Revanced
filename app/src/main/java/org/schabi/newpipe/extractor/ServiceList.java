package org.schabi.newpipe.extractor;

import java.util.List;

import org.schabi.newpipe.extractor.services.youtube.YoutubeService;

/**
 * Stands in for the extractor's own list, like {@link org.schabi.newpipe.extractor.utils.Utils}: the app asks it for YouTube
 * alone, and the list's other services (SoundCloud, PeerTube, Bandcamp, media.ccc.de) came along unused.
 */
public final class ServiceList {
    public static final YoutubeService YouTube = new YoutubeService(0);

    private static final List<StreamingService> SERVICES = List.of(YouTube);

    private ServiceList() {
    }

    public static List<StreamingService> all() {
        return SERVICES;
    }
}
