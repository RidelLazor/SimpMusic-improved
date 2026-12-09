import org.polemusic.discord.NativeBridge;
import java.util.concurrent.ExecutionException;
public class BridgeSmoke {
    public static void main(String[] args) throws Exception {
        NativeBridge bridge = new NativeBridge(1);
        assert bridge.state().get() == 0;
        assert !bridge.update("🎶 Kangen", "Dewa 19", 1, 2).get();
        bridge.setSharing(true).get();
        assert !bridge.update("🎶 Kangen", "Dewa 19", 1, 2).get();
        bridge.clear().get();
        assert bridge.presenceState().get() == 0;
        bridge.logout().get();
        assert bridge.presenceState().get() == 0;
        bridge.close();
        bridge.close();
        try { bridge.state().get(); throw new AssertionError("closed bridge accepted a call"); }
        catch (ExecutionException expected) { }
    }
}
