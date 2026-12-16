package com.viitube.proxy.proto;

import java.util.List;

/**
 * The bar of channel pictures over the Subscriptions feed, as YouTube 12.45.56 reads it (field
 * numbers from its smali): the section list's subMenu (sectionListRenderer afdh field 5, a union
 * afdi) holds channelListSubMenuRenderer (abza, 48479645), whose contents (field 1, union abzb)
 * are channelListSubMenuAvatarRenderer entries (abyy, 48474525): thumbnail = 1, navigation
 * endpoint = 3, title = 8. The app draws them with layout channel_list_sub_menu(_avatar).
 * Style = 2 (abyz {1}): 3 draws each title under its picture. Field 3 is the endpoint of the
 * arrow at the end of the bar. On YouTube 14.38.53, field 6 instead holds a native button union
 * (buttonRenderer 65153809), allowing a text label and navigation endpoint.
 */
public final class ChannelBarProto extends ProtoMessage {

    /** One channel of the bar. */
    public static final class Channel {
        final String id;
        final String name;
        final String avatar;
        final String params;

        public Channel(String id, String name, String avatar) {
            this(id, name, avatar, null);
        }

        /** An entry opening browse {@code id} with {@code params} (a Trending category). */
        public Channel(String id, String name, String avatar, String params) {
            this.id = id;
            this.name = name;
            this.avatar = avatar;
            this.params = params;
        }
    }

    private final List<Channel> channels;
    private int style;
    private String allBrowseId;
    private String allButtonText;

    public ChannelBarProto(List<Channel> channels) {
        this.channels = channels;
    }

    /** Titles under the pictures (style 3), as the Trending categories have them. */
    public ChannelBarProto withTitles() {
        style = 3;
        return this;
    }

    /** An "ALL" link at the end of the bar, opening {@code browseId}. */
    public ChannelBarProto withAll(String browseId) {
        allBrowseId = browseId;
        return this;
    }

    /** A text button in place of the arrow, for clients that support menu field 6. */
    public ChannelBarProto withAllButton(String browseId, String text) {
        allBrowseId = browseId;
        allButtonText = text;
        return this;
    }

    @Override
    public void writeTo(ProtoWriter writer) {
        ProtoWriter menu = new ProtoWriter();                    // abza
        for (Channel channel : channels) {
            ProtoWriter avatar = new ProtoWriter();              // abyy
            ProtoWriter size = new ProtoWriter();
            size.writeString(1, channel.avatar);
            size.writeInt32(2, 88);
            size.writeInt32(3, 88);
            ProtoWriter thumbnails = new ProtoWriter();          // afov
            thumbnails.writeBytes(1, size.toByteArray());
            avatar.writeBytes(1, thumbnails.toByteArray());
            VideoListProto.BrowseNavigation.BrowseData browse =
                    new VideoListProto.BrowseNavigation.BrowseData().setBrowseId(channel.id);
            if (channel.params != null) browse.setParams(channel.params);
            if (channel.id.startsWith("UC")) browse.setCanonicalBaseUrl("/channel/" + channel.id);
            avatar.writeMessage(3, new VideoListProto.BrowseNavigation().setData(browse));
            ProtoWriter run = new ProtoWriter();
            run.writeString(1, channel.name);
            ProtoWriter title = new ProtoWriter();               // addp {runs = 1}
            title.writeBytes(1, run.toByteArray());
            avatar.writeBytes(8, title.toByteArray());
            ProtoWriter entry = new ProtoWriter();               // abzb
            entry.writeBytes(48474525, avatar.toByteArray());
            menu.writeBytes(1, entry.toByteArray());
        }
        if (style != 0) {
            ProtoWriter styleMessage = new ProtoWriter();        // abyz
            styleMessage.writeInt32(1, style);
            menu.writeBytes(2, styleMessage.toByteArray());
        }
        if (allBrowseId != null) {
            VideoListProto.BrowseNavigation navigation = new VideoListProto.BrowseNavigation().setData(
                    new VideoListProto.BrowseNavigation.BrowseData().setBrowseId(allBrowseId));
            // The newer button and legacy arrow occupy the same oneof. Older clients that do not
            // recognize field 6 keep field 3; newer clients select the later button.
            menu.writeMessage(3, navigation);
            if (allButtonText != null) {
                ProtoWriter run = new ProtoWriter();
                run.writeString(1, allButtonText);
                ProtoWriter text = new ProtoWriter();
                text.writeBytes(1, run.toByteArray());
                ProtoWriter button = new ProtoWriter();
                // Style 13 selects the call-to-action color and transparent background in 14.38.53.
                button.writeInt32(1, 13);
                button.writeBytes(5, text.toByteArray());
                button.writeMessage(9, navigation);
                ProtoWriter buttonUnion = new ProtoWriter();
                buttonUnion.writeBytes(65153809, button.toByteArray());
                menu.writeBytes(6, buttonUnion.toByteArray());
            }
        }
        writer.writeBytes(48479645, menu.toByteArray());         // afdi
    }

    @Override
    public void mergeFrom(ProtoReader reader) throws java.io.IOException {
        while (reader.hasMore()) reader.skip(reader.readTag());
    }
}
