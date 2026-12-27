package android.net;

import android.os.Parcel;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Pure JVM test double for android.net.Uri (lives strictly in src/test).
 */
public final class TestUri extends Uri {
    private final String value;

    public TestUri(String value) {
        this.value = value;
    }

    @Override public boolean isHierarchical() { return true; }
    @Override public boolean isRelative() { return false; }
    @Override public String getSchemeSpecificPart() { return value; }
    @Override public String getEncodedSchemeSpecificPart() { return value; }
    @Override public String getAuthority() { return null; }
    @Override public String getEncodedAuthority() { return null; }
    @Override public String getUserInfo() { return null; }
    @Override public String getEncodedUserInfo() { return null; }
    @Override public String getHost() { return null; }
    @Override public int getPort() { return -1; }
    @Override public String getPath() { return value; }
    @Override public String getEncodedPath() { return value; }
    @Override public String getQuery() { return null; }
    @Override public String getEncodedQuery() { return null; }
    @Override public String getFragment() { return null; }
    @Override public String getEncodedFragment() { return null; }
    @Override public List<String> getPathSegments() { return Collections.emptyList(); }
    @Override public String getLastPathSegment() { return null; }
    @Override public String getScheme() { return "content"; }
    @Override public Set<String> getQueryParameterNames() { return Collections.emptySet(); }
    @Override public List<String> getQueryParameters(String key) { return Collections.emptyList(); }
    @Override public String getQueryParameter(String key) { return null; }
    @Override public Builder buildUpon() { throw new UnsupportedOperationException(); }
    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(Parcel dest, int flags) {}
    @Override public String toString() { return value; }
}
