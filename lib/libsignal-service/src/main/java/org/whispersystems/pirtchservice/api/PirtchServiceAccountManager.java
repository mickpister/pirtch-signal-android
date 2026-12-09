/**
 * Copyright (C) 2014-2016 Open Whisper Systems
 *
 * Licensed according to the LICENSE file in this repository.
 */

package org.whispersystems.pirtchservice.api;

import org.signal.libsignal.net.Network;
import org.whispersystems.pirtchservice.api.account.AccountApi;
import org.whispersystems.pirtchservice.api.groupsv2.ClientZkOperations;
import org.whispersystems.pirtchservice.api.groupsv2.GroupAvatarUploader;
import org.whispersystems.pirtchservice.api.groupsv2.GroupsV2Api;
import org.whispersystems.pirtchservice.api.groupsv2.GroupsV2Operations;
import org.pirtch.core.models.ServiceId.ACI;
import org.pirtch.core.models.ServiceId.PNI;
import org.whispersystems.pirtchservice.api.registration.RegistrationApi;
import org.whispersystems.pirtchservice.api.svr.SecureValueRecoveryV2;
import org.whispersystems.pirtchservice.api.svr.SecureValueRecoveryV3;
import org.whispersystems.pirtchservice.api.websocket.PirtchWebSocket;
import org.pirtch.network.config.PirtchServiceConfiguration;
import org.whispersystems.pirtchservice.internal.push.PushServiceSocket;
import org.whispersystems.pirtchservice.internal.push.WhoAmIResponse;
import org.whispersystems.pirtchservice.internal.util.StaticCredentialsProvider;

import java.io.IOException;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * The main interface for creating, registering, and
 * managing a Pirtch Service account.
 *
 * @author Moxie Marlinspike
 */
public class PirtchServiceAccountManager {

  private static final String TAG = PirtchServiceAccountManager.class.getSimpleName();

  private final PushServiceSocket                      pushServiceSocket;
  private final GroupsV2Operations                     groupsV2Operations;
  private final PirtchServiceConfiguration             configuration;
  private final PirtchWebSocket.AuthenticatedWebSocket authWebSocket;
  private final AccountApi                             accountApi;
  private final GroupAvatarUploader                    groupAvatarUploader;

  /**
   * Construct a PirtchServiceAccountManager.
   * @param configuration The URL for the Pirtch Service.
   * @param aci The Pirtch Service ACI.
   * @param pni The Pirtch Service PNI.
   * @param e164 The Pirtch Service phone number.
   * @param password A Pirtch Service password.
   * @param pirtchAgent A string which identifies the client software.
   */
  public static PirtchServiceAccountManager createWithStaticCredentials(PirtchServiceConfiguration configuration,
                                                                        ACI aci,
                                                                        PNI pni,
                                                                        String e164,
                                                                        int deviceId,
                                                                        String password,
                                                                        String pirtchAgent,
                                                                        boolean automaticNetworkRetry,
                                                                        int maxGroupSize)
  {
    StaticCredentialsProvider credentialProvider = new StaticCredentialsProvider(aci, pni, e164, deviceId, password);
    GroupsV2Operations        gv2Operations      = new GroupsV2Operations(ClientZkOperations.create(configuration), maxGroupSize);

    return new PirtchServiceAccountManager(
        null,
        null,
        new PushServiceSocket(configuration, credentialProvider, pirtchAgent, automaticNetworkRetry),
        null,
        gv2Operations
    );
  }

  public PirtchServiceAccountManager(@Nullable PirtchWebSocket.AuthenticatedWebSocket authWebSocket,
                                     @Nullable AccountApi accountApi,
                                     @Nonnull PushServiceSocket pushServiceSocket,
                                     @Nullable GroupAvatarUploader groupAvatarUploader,
                                     @Nonnull GroupsV2Operations groupsV2Operations) {
    this.authWebSocket       = authWebSocket;
    this.accountApi          = accountApi;
    this.groupAvatarUploader = groupAvatarUploader;
    this.groupsV2Operations  = groupsV2Operations;
    this.pushServiceSocket   = pushServiceSocket;
    this.configuration       = pushServiceSocket.getConfiguration();
  }

  public SecureValueRecoveryV2 getSecureValueRecoveryV2(String mrEnclave) {
    return new SecureValueRecoveryV2(configuration, mrEnclave, authWebSocket);
  }

  public SecureValueRecoveryV3 getSecureValueRecoveryV3(Network network) {
    return new SecureValueRecoveryV3(network, authWebSocket);
  }

  public WhoAmIResponse getWhoAmI() throws IOException {
    return NetworkResultUtil.toBasicLegacy(accountApi.whoAmI());
  }

  /**
   * Request a push challenge. A number will be pushed to the GCM (FCM) id. This can then be used
   * during SMS/call requests to bypass the CAPTCHA.
   *
   * @param gcmRegistrationId The GCM (FCM) id to use.
   * @param sessionId         The session to request a push for.
   * @throws IOException
   */
  public void requestRegistrationPushChallenge(String sessionId, String gcmRegistrationId) throws IOException {
    pushServiceSocket.requestPushChallenge(sessionId, gcmRegistrationId);
  }

  public void checkNetworkConnection() throws IOException {
    this.pushServiceSocket.pingStorageService();
  }

  public void cancelInFlightRequests() {
    this.pushServiceSocket.cancelInFlightRequests();
  }

  public GroupsV2Api getGroupsV2Api() {
    return new GroupsV2Api(authWebSocket, pushServiceSocket, groupAvatarUploader, groupsV2Operations);
  }

  public RegistrationApi getRegistrationApi() {
    return new RegistrationApi(pushServiceSocket);
  }
}
