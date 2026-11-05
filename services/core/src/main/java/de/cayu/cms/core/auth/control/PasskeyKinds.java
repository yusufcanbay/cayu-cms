package de.cayu.cms.core.auth.control;

import java.util.Map;
import java.util.UUID;

/**
 * Where a passkey is kept, from the AAGUID the device sends when it is set up — so people recognise their devices
 * ("Windows Hello", "iPhone / Mac"). A fixed list in CaYu, nothing is looked up outside. Unknown or zero AAGUID
 * (some devices do not tell) → {@link #OTHER}. The admin translates the key.
 */
public final class PasskeyKinds {

    public static final String OTHER = "other";

    // source: the community list github.com/passkeydeveloper/passkey-authenticator-aaguids (only well-known entries)
    /** Device kind by AAGUID — package-private for PasskeyKindsTest (services/contracts/lists.json). */
    static final Map<UUID, String> KINDS = Map.ofEntries(
            Map.entry(UUID.fromString("08987058-cadc-4b81-b6e1-30de50dcbe96"), "windows"),
            Map.entry(UUID.fromString("9ddd1817-af5a-4672-a2b9-3e3dd95000a9"), "windows"),
            Map.entry(UUID.fromString("6028b017-b1d4-4c02-b4b3-afcdafc96bb2"), "windows"),
            Map.entry(UUID.fromString("fbfc3007-154e-4ecc-8c0b-6e020557d7bd"), "apple"),
            Map.entry(UUID.fromString("dd4ec289-e01d-41c9-bb89-70fa845d4bf2"), "apple"),
            Map.entry(UUID.fromString("ea9b8d66-4d01-1d21-3ce4-b6b48cb575d4"), "google"),
            Map.entry(UUID.fromString("adce0002-35bc-c60a-648b-0b25f1f05503"), "chrome"),
            Map.entry(UUID.fromString("53414d53-554e-4700-0000-000000000000"), "samsung"),
            Map.entry(UUID.fromString("bada5566-a7aa-401f-bd96-45619a55120d"), "onepassword"),
            Map.entry(UUID.fromString("d548826e-79b4-db40-a3d8-11116f7e8349"), "bitwarden"),
            Map.entry(UUID.fromString("fdb141b2-5d84-443e-8a35-4698c205a502"), "keepassxc"),
            Map.entry(UUID.fromString("ee882879-721c-4913-9775-3dfcce97072a"), "securityKey"),
            Map.entry(UUID.fromString("fa2b99dc-9e39-4257-8f92-4a30d23c4118"), "securityKey"),
            Map.entry(UUID.fromString("2fc0579f-8113-47ea-b116-bb5a8db9202a"), "securityKey"),
            Map.entry(UUID.fromString("cb69481e-8ff7-4039-93ec-0a2729a154a8"), "securityKey"),
            Map.entry(UUID.fromString("c5ef55ff-ad9a-4b9f-b580-adebafe026d0"), "securityKey"));

    private PasskeyKinds() {
    }

    public static String of(final UUID aaguid) {
        if (aaguid == null) {
            return OTHER;
        }
        return KINDS.getOrDefault(aaguid, OTHER);
    }
}
