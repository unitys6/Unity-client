package unity.modules.exploration;

import unity.UnityClient;
import unity.utils.Finds;
import unity.utils.Proof;

/** Goes to a find, digs down to it, and says whether it really is a base. For the modules that search by themselves. */
final class BaseCheck {
    /** YOURS: you took over. STUCK: it couldn't be dug to for want of a tool or because the ground isn't sent, so somebody has to see to it. */
    enum Result { GOING, CERTAIN, NOTHING, STUCK, YOURS }

    /** From how many percent on a place is worth a look by yourself, how long the last blocks get to arrive once it's down there, and how long it may take in all. */
    private static final int LIKELY = 50, ARRIVE = 80, LONGEST = 20 * 60 * 15;

    private Finds.Hit hit;
    private Proof proof;
    private int clock, down;

    void begin(Finds.Hit what) {
        hit = what;
        clock = down = 0;
        proof = Proof.at(hit.x(), hit.y(), hit.z());
        dig().to(hit);
    }

    private static DigDown dig() {
        return UnityClient.get().modules.get(DigDown.class);
    }

    Result tick() {
        clock++;
        if (clock % 5 == 0) proof = Proof.at(hit.x(), hit.y(), hit.z());
        if (proof.certain()) {
            cancel();
            return Result.CERTAIN;
        }
        if (dig().isEnabled()) {
            if (clock < LONGEST) return Result.GOING;
            cancel();
            return Result.NOTHING;
        }
        switch (dig().end()) {
            case YOURS -> {
                return Result.YOURS;
            }
            case TOOL -> {
                return Result.STUCK;
            }
            default -> {
                if (++down < ARRIVE) return Result.GOING;
            }
        }
        // Down there everything around has been sent. A single chest is somebody's too when no structure accounts for it.
        proof = Proof.at(hit.x(), hit.y(), hit.z());
        boolean there = dig().end() == DigDown.End.ARRIVED || dig().end() == DigDown.End.BLOCK;
        if (proof.certain() || proof.real() >= (there && hit.hidden() ? 1 : 2)) {
            proof = new Proof(1, proof.real(), proof.what());
            return Result.CERTAIN;
        }
        // Nobody has seen that there's nothing, and it looked like a base from above.
        return dig().end() == DigDown.End.UNSENT && proof.percent() >= LIKELY ? Result.STUCK : Result.NOTHING;
    }

    void cancel() {
        if (dig().isEnabled()) dig().setEnabled(false);
    }

    Finds.Hit hit() {
        return hit;
    }

    /** What's there: the blocks that were seen, or what was only listed. */
    String what() {
        return proof == null || proof.what().isEmpty() ? hit.what() : proof.what();
    }

    int percent() {
        return proof == null ? 0 : proof.percent();
    }

    /** Why it ended, in the digger's words. */
    String why() {
        return dig().why();
    }
}
