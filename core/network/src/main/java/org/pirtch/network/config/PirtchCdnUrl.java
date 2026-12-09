package org.pirtch.network.config;



import okhttp3.ConnectionSpec;

public class PirtchCdnUrl extends PirtchUrl {
  public PirtchCdnUrl(String url, TrustStore trustStore) {
    super(url, trustStore);
  }

  public PirtchCdnUrl(String url, String hostHeader, TrustStore trustStore, ConnectionSpec connectionSpec) {
    super(url, hostHeader, trustStore, connectionSpec);
  }
}
