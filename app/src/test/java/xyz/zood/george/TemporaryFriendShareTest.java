package xyz.zood.george;

import io.pijun.george.api.CommType;
import io.pijun.george.api.OscarClient;
import io.pijun.george.api.UserComm;
import org.junit.Test;

import static org.junit.Assert.*;

public class TemporaryFriendShareTest {
    @Test public void decodesIosGrantWithSeparateLiveAndVisibilityDeadlines() {
        UserComm grant = OscarClient.sGson.fromJson("{\"type\":\"temporary_sharing_grant\","
                + "\"drop_box\":\"AAAAAAAAAAAAAAAAAAAAAA==\",\"time\":1000,"
                + "\"temporary_ends_at\":2000,\"temporary_visible_until\":88400000}", UserComm.class);
        assertTrue(grant.isValid());
        assertEquals(CommType.TemporarySharingGrant, grant.type);
        assertEquals(16, grant.dropBox.length);
        var share = new TemporaryFriendShares.Share(grant.dropBox, grant.time, grant.temporaryEndsAt,
                grant.temporaryVisibleUntil, false, null);
        assertTrue(share.live(1999));
        assertFalse(share.live(2000));
        assertTrue(share.visible(2000));
        assertFalse(share.visible(grant.temporaryVisibleUntil));
        grant.temporaryVisibleUntil = 1999L;
        assertFalse(grant.isValid());
    }

    @Test public void stoppedShareNeverAllowsLocationDisplay() {
        var share = new TemporaryFriendShares.Share(new byte[16], 1000, 2000, 3000, true, null);
        assertFalse(share.live(1500));
        assertFalse(share.visible(1500));
        var stop = UserComm.newTemporaryShare(CommType.TemporarySharingStop, share.box, share.start, null, null);
        assertTrue(OscarClient.sGson.fromJson(OscarClient.sGson.toJson(stop), UserComm.class).isValid());
    }
}
