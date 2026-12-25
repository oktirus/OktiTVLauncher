package ua.oktirus.tv.okti.updates;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowSigningInfo;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
public class UpdateInstallerTest {
    private static final String PKG = "ua.oktirus.tv.okti";
    private static final Signature OKTI_CERT = new Signature(new byte[]{1, 2, 3, 4, 5, 6, 7, 8});
    private static final Signature OTHER_CERT = new Signature(new byte[]{9, 8, 7, 6, 5, 4, 3, 2});

    private static ReleaseUpdate sampleUpdate(long versionCode) {
        try {
            JSONObject manifest = new JSONObject()
                    .put("schemaVersion", 1)
                    .put("applicationId", PKG)
                    .put("versionCode", versionCode)
                    .put("versionName", "1.4.6")
                    .put("bytes", 758_308L)
                    .put("sha256", "cf1ac1468926fc0cad8158c55505557cbf4eec7b9d3c65361dc4054624d29072")
                    .put("apkName", "OktiTV-1.4.6-release.apk")
                    .put("notes", "Test notes");
            return ReleaseUpdate.parse(manifest, "https://github.com/oktirus/OktiTVLauncher/releases/download/v1.4.6/update.json");
        } catch (Exception error) {
            throw new AssertionError(error);
        }
    }

    @SuppressWarnings("deprecation")
    private static PackageInfo packageInfo(String pkg, long versionCode, Signature modernCert, Signature legacyCert) {
        PackageInfo info = new PackageInfo();
        info.packageName = pkg;
        if (Build.VERSION.SDK_INT >= 28) {
            info.setLongVersionCode(versionCode);
            if (modernCert != null) {
                SigningInfo signingInfo = new SigningInfo();
                ((ShadowSigningInfo) Shadow.extract(signingInfo)).setSignatures(new Signature[]{modernCert});
                info.signingInfo = signingInfo;
            }
        } else {
            info.versionCode = (int) versionCode;
        }
        if (legacyCert != null) {
            info.signatures = new Signature[]{legacyCert};
        }
        return info;
    }

    @Test
    @Config(sdk = 28)
    @SuppressWarnings("deprecation")
    public void acceptsArchiveWhenAndroid9To11LeavesSigningInfoNullOnModernFlag() throws Exception {
        List<Integer> archiveFlags = new ArrayList<>();
        UpdateInstaller.PackageReader reader = new UpdateInstaller.PackageReader() {
            @Override
            public PackageInfo archive(String path, int flags) {
                archiveFlags.add(flags);
                if (flags == PackageManager.GET_SIGNING_CERTIFICATES) {
                    // Exact Android 9-11 AOSP bug (b/159537841): signingInfo and signatures are both null.
                    return packageInfo(PKG, 11L, null, null);
                }
                if (flags == PackageManager.GET_SIGNATURES) {
                    return packageInfo(PKG, 11L, null, OKTI_CERT);
                }
                return packageInfo(PKG, 11L, null, null);
            }

            @Override
            public PackageInfo installed(String packageName, int flags) {
                return packageInfo(packageName, 10L, OKTI_CERT, null);
            }
        };

        UpdateInstaller.verifyPackage(reader, PKG, new File("OktiTV-1.4.6-release.apk"), sampleUpdate(11L));

        assertEquals(Arrays.asList(
                PackageManager.GET_SIGNING_CERTIFICATES,
                PackageManager.GET_SIGNING_CERTIFICATES | PackageManager.GET_SIGNATURES,
                PackageManager.GET_SIGNATURES
        ), archiveFlags);
    }

    @Test
    @Config(sdk = 30)
    @SuppressWarnings("deprecation")
    public void acceptsArchiveWhenCombinedFlagPopulatesSigningInfo() throws Exception {
        List<Integer> archiveFlags = new ArrayList<>();
        UpdateInstaller.PackageReader reader = new UpdateInstaller.PackageReader() {
            @Override
            public PackageInfo archive(String path, int flags) {
                archiveFlags.add(flags);
                if ((flags & PackageManager.GET_SIGNATURES) != 0) {
                    return packageInfo(PKG, 11L, OKTI_CERT, OKTI_CERT);
                }
                return packageInfo(PKG, 11L, null, null);
            }

            @Override
            public PackageInfo installed(String packageName, int flags) {
                return packageInfo(packageName, 10L, OKTI_CERT, null);
            }
        };

        UpdateInstaller.verifyPackage(reader, PKG, new File("OktiTV-1.4.6-release.apk"), sampleUpdate(11L));

        assertEquals(Arrays.asList(
                PackageManager.GET_SIGNING_CERTIFICATES,
                PackageManager.GET_SIGNING_CERTIFICATES | PackageManager.GET_SIGNATURES
        ), archiveFlags);
    }

    @Test
    @Config(sdk = 34)
    public void usesModernFlagOnlyWhenSigningInfoIsPresent() throws Exception {
        List<Integer> archiveFlags = new ArrayList<>();
        List<Integer> installedFlags = new ArrayList<>();
        UpdateInstaller.PackageReader reader = new UpdateInstaller.PackageReader() {
            @Override
            public PackageInfo archive(String path, int flags) {
                archiveFlags.add(flags);
                return packageInfo(PKG, 11L, OKTI_CERT, null);
            }

            @Override
            public PackageInfo installed(String packageName, int flags) {
                installedFlags.add(flags);
                return packageInfo(packageName, 10L, OKTI_CERT, null);
            }
        };

        UpdateInstaller.verifyPackage(reader, PKG, new File("OktiTV-1.4.6-release.apk"), sampleUpdate(11L));

        assertEquals(Collections.singletonList(PackageManager.GET_SIGNING_CERTIFICATES), archiveFlags);
        assertEquals(Collections.singletonList(PackageManager.GET_SIGNING_CERTIFICATES), installedFlags);
    }

    @Test
    @Config(sdk = 28)
    @SuppressWarnings("deprecation")
    public void rejectsMismatchedSignatureEvenThroughLegacyFallback() {
        UpdateInstaller.PackageReader reader = new UpdateInstaller.PackageReader() {
            @Override
            public PackageInfo archive(String path, int flags) {
                if ((flags & PackageManager.GET_SIGNATURES) != 0) {
                    return packageInfo(PKG, 11L, null, OTHER_CERT);
                }
                return packageInfo(PKG, 11L, null, null);
            }

            @Override
            public PackageInfo installed(String packageName, int flags) {
                return packageInfo(packageName, 10L, OKTI_CERT, null);
            }
        };

        IOException error = assertThrows(IOException.class,
                () -> UpdateInstaller.verifyPackage(reader, PKG, new File("foreign.apk"), sampleUpdate(11L)));
        assertTrue(error.getMessage().contains("Підпис APK відрізняється"));
    }

    @Test
    @Config(sdk = 28)
    public void rejectsArchiveWithNoCertificatesAcrossAllFlags() {
        UpdateInstaller.PackageReader reader = new UpdateInstaller.PackageReader() {
            @Override
            public PackageInfo archive(String path, int flags) {
                return packageInfo(PKG, 11L, null, null);
            }

            @Override
            public PackageInfo installed(String packageName, int flags) {
                return packageInfo(packageName, 10L, OKTI_CERT, null);
            }
        };

        IOException error = assertThrows(IOException.class,
                () -> UpdateInstaller.verifyPackage(reader, PKG, new File("unsigned.apk"), sampleUpdate(11L)));
        assertTrue(error.getMessage().contains("Підпис APK відрізняється"));
    }

    @Test
    @Config(sdk = 28)
    public void rejectsWrongPackageOrDowngrade() {
        UpdateInstaller.PackageReader wrongPkg = new UpdateInstaller.PackageReader() {
            @Override
            public PackageInfo archive(String path, int flags) {
                return packageInfo("ua.other.launcher", 11L, OKTI_CERT, null);
            }

            @Override
            public PackageInfo installed(String packageName, int flags) {
                return packageInfo(packageName, 10L, OKTI_CERT, null);
            }
        };
        assertThrows(IOException.class,
                () -> UpdateInstaller.verifyPackage(wrongPkg, PKG, new File("other.apk"), sampleUpdate(11L)));

        UpdateInstaller.PackageReader downgrade = new UpdateInstaller.PackageReader() {
            @Override
            public PackageInfo archive(String path, int flags) {
                return packageInfo(PKG, 10L, OKTI_CERT, null);
            }

            @Override
            public PackageInfo installed(String packageName, int flags) {
                return packageInfo(packageName, 10L, OKTI_CERT, null);
            }
        };
        assertThrows(IOException.class,
                () -> UpdateInstaller.verifyPackage(downgrade, PKG, new File("same.apk"), sampleUpdate(10L)));
    }

    @Test
    @Config(sdk = 26)
    @SuppressWarnings("deprecation")
    public void worksOnApi26LegacySignaturesPath() throws Exception {
        List<Integer> archiveFlags = new ArrayList<>();
        UpdateInstaller.PackageReader reader = new UpdateInstaller.PackageReader() {
            @Override
            public PackageInfo archive(String path, int flags) {
                archiveFlags.add(flags);
                return packageInfo(PKG, 11L, null, OKTI_CERT);
            }

            @Override
            public PackageInfo installed(String packageName, int flags) {
                return packageInfo(packageName, 10L, null, OKTI_CERT);
            }
        };

        UpdateInstaller.verifyPackage(reader, PKG, new File("OktiTV-1.4.6-release.apk"), sampleUpdate(11L));

        assertEquals(Collections.singletonList(PackageManager.GET_SIGNATURES), archiveFlags);
    }
}
