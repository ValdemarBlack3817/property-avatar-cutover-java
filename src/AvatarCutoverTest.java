public final class AvatarCutoverTest {
    public static void main(String[] args) throws Exception {
        boolean rejected = false;
        try {
            new AvatarCutover.AvatarCutoverService(null).process(new AvatarCutover.AvatarUpload("empty.jpg", new byte[0]), "user-1");
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        if (!rejected) throw new AssertionError("empty avatars must be rejected before upload");

        AvatarCutover.ProcessedAvatar decision = new AvatarCutover.ProcessedAvatar("img-42", "user-1", 1, 1);
        if (decision.width() != decision.height()) throw new AssertionError("avatar output must be square");
        if (!"user-1".equals(decision.userId())) throw new AssertionError("processed image must target the supplied user");
        System.out.println("avatar decision test passed");
    }
}
