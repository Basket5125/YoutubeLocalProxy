package com.viitube.proxy;

import com.viitube.proxy.proto.ProtoWriter;
import com.viitube.proxy.proto.VideoListProto;
import java.util.ArrayList;
import java.util.List;

/** Native 14.38.53 poll presentation; choices are simulated locally, not sent to YouTube. */
final class DummyPoll {
    static final String ACTION = "VTP_DUMMY_POLL";
    private static long lastVersion;
    final List<Choice> choices = new ArrayList<Choice>();
    String totalVotes = "";

    static final class Choice {
        String text = "";
        double selected = Double.NaN;
        double notSelected = Double.NaN;
    }

    private static synchronized long nextVersion() {
        lastVersion = Math.max(System.currentTimeMillis(), lastVersion + 1);
        return lastVersion;
    }

    private static byte[] text(String value) {
        return new VideoListProto.TextRuns().addRun(
                new VideoListProto.TextRuns.TextRun().setText(value)).toByteArray();
    }

    private static byte[] field(int number, byte[] value) {
        ProtoWriter out = new ProtoWriter();
        out.writeBytes(number, value);
        return out.toByteArray();
    }

    private static byte[] select(int index, String total) {
        ProtoWriter update = new ProtoWriter();
        // The native updater treats index zero as selected only with NO_VOTE (10).
        update.writeInt32(1, index == 0 ? 10 : 20);
        if (!total.isEmpty()) update.writeBytes(2, text(total));
        update.writeInt32(3, index);
        ProtoWriter endpoint = new ProtoWriter();
        endpoint.writeString(1, ACTION);
        endpoint.writeBytes(2, field(139609360, update.toByteArray()));
        return field(65929205, endpoint.toByteArray());
    }

    byte[] renderer() {
        ProtoWriter poll = new ProtoWriter();
        boolean hasRatios = true;
        for (Choice choice : choices) {
            if (!valid(choice.selected) || !valid(choice.notSelected)) hasRatios = false;
        }
        for (int i = 0; i < choices.size(); i++) {
            Choice choice = choices.get(i);
            double fallback = 1.0 / choices.size();
            double selected = hasRatios ? choice.selected : fallback;
            double notSelected = hasRatios ? choice.notSelected : fallback;
            ProtoWriter option = new ProtoWriter();
            option.writeBytes(1, text(choice.text));
            byte[] action = select(i, totalVotes);
            option.writeBytes(9, action);
            option.writeBytes(10, action);
            option.writeFixed64(11, Double.doubleToLongBits(selected));
            option.writeBytes(12, text(Math.round(selected * 100) + "%"));
            option.writeFixed64(13, Double.doubleToLongBits(notSelected));
            option.writeBytes(14, text(Math.round(notSelected * 100) + "%"));
            poll.writeBytes(2, option.toByteArray());
        }
        if (!totalVotes.isEmpty()) poll.writeBytes(6, text(totalVotes));
        poll.writeInt64(10, nextVersion());
        return poll.toByteArray();
    }

    private static boolean valid(double ratio) {
        return !Double.isNaN(ratio) && !Double.isInfinite(ratio) && ratio >= 0 && ratio <= 1;
    }
}
