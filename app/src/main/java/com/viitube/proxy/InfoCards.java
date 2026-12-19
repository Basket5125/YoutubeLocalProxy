package com.viitube.proxy;

import com.viitube.proxy.proto.AndroidPlayerProto;
import com.viitube.proxy.proto.AndroidPlayerProto.Root.InfoCards.Collection;
import com.viitube.proxy.proto.AndroidPlayerProto.Root.InfoCards.Collection.CardContainer;
import com.viitube.proxy.proto.AndroidPlayerProto.Root.InfoCards.Collection.CardContainer.Card;
import com.viitube.proxy.proto.AndroidPlayerProto.Root.InfoCards.Collection.CardContainer.Card.Content.VideoCard;
import org.json.JSONArray;
import org.json.JSONObject;

/** Builds non-navigating native video cards from the video cards returned by YouTube. */
final class InfoCards {
    private InfoCards() { }

    static AndroidPlayerProto.Root.InfoCards fromPlayer(JSONObject player) {
        JSONObject cards = player.optJSONObject("cards");
        JSONObject renderer = cards == null ? null : cards.optJSONObject("cardCollectionRenderer");
        JSONArray entries = renderer == null ? null : renderer.optJSONArray("cards");
        if (entries == null) return null;

        Collection collection = new Collection();
        String header = text(renderer.optJSONObject("headerText"));
        if (!header.isEmpty()) collection.setHeader(formatted(header));
        for (int i = 0; i < entries.length(); i++) {
            JSONObject wrapper = entries.optJSONObject(i);
            JSONObject card = wrapper == null ? null : wrapper.optJSONObject("cardRenderer");
            JSONObject content = card == null ? null : card.optJSONObject("content");
            JSONObject video = content == null ? null : content.optJSONObject("videoInfoCardContentRenderer");
            if (video == null) continue;
            String title = text(video.optJSONObject("videoTitle"));
            JSONArray cues = card.optJSONArray("cueRanges");
            JSONObject cue = cues == null ? null : cues.optJSONObject(0);
            if (title.isEmpty()) continue;

            VideoCard nativeVideo = new VideoCard().setTitle(formatted(title));
            nativeVideo.setChannel(formatted(text(video.optJSONObject("channelName"))));
            nativeVideo.setViews(formatted(text(video.optJSONObject("viewCountText"))));
            nativeVideo.setLength(formatted(text(video.optJSONObject("lengthString"))));
            JSONObject images = video.optJSONObject("videoThumbnail");
            JSONArray thumbnails = images == null ? null : images.optJSONArray("thumbnails");
            VideoCard.ThumbnailList thumbnailList = new VideoCard.ThumbnailList();
            if (thumbnails != null) {
                for (int j = 0; j < thumbnails.length(); j++) {
                    JSONObject thumbnail = thumbnails.optJSONObject(j);
                    if (thumbnail == null || thumbnail.optString("url", "").isEmpty()) continue;
                    thumbnailList.addThumbnail(new VideoCard.ThumbnailList.Thumbnail()
                            .setUrl(thumbnail.optString("url", ""))
                            .setWidth(thumbnail.optInt("width", 0))
                            .setHeight(thumbnail.optInt("height", 0)));
                }
            }
            nativeVideo.setThumbnail(thumbnailList);
            JSONObject teaser = card.optJSONObject("teaser");
            JSONObject teaserRenderer = teaser == null ? null : teaser.optJSONObject("simpleCardTeaserRenderer");
            String message = teaserRenderer == null ? "" : text(teaserRenderer.optJSONObject("message"));
            if (message.isEmpty()) message = title;
            Card nativeCard = new Card()
                    .setTeaser(new Card.TeaserContainer().setTeaser(
                            new Card.TeaserContainer.TeaserRenderer().setMessage(formatted(message))))
                    .setContent(new Card.Content().setVideo(nativeVideo));
            if (cue != null) {
                long start = cue.optLong("startCardActiveMs", -1);
                long duration = cue.optLong("teaserDurationMs", -1);
                long iconDuration = cue.optLong("iconAfterTeaserMs", -1);
                if (start >= 0 && duration > 0 && iconDuration >= 0) {
                    nativeCard.addCue(new Card.CueRange().setStart(start)
                            .setTeaserDuration(duration).setIconAfterTeaser(iconDuration));
                }
            }
            collection.addCard(new CardContainer().setCard(nativeCard));
        }
        return collection.getCardCount() == 0 ? null
                : new AndroidPlayerProto.Root.InfoCards().setCollection(collection);
    }

    private static AndroidPlayerProto.TextRuns formatted(String text) {
        return new AndroidPlayerProto.TextRuns().setSimpleText(text);
    }

    private static String text(JSONObject value) {
        if (value == null) return "";
        String simple = value.optString("simpleText", "");
        if (!simple.isEmpty()) return simple;
        JSONArray runs = value.optJSONArray("runs");
        StringBuilder text = new StringBuilder();
        if (runs != null) {
            for (int i = 0; i < runs.length(); i++) {
                JSONObject run = runs.optJSONObject(i);
                if (run != null) text.append(run.optString("text", ""));
            }
        }
        return text.toString();
    }
}
