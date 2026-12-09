package org.whispersystems.pirtchservice.api.messages;

import org.whispersystems.pirtchservice.api.push.PirtchServiceAddress;

import java.util.List;

public class PirtchServiceStoryMessageRecipient {

  private final PirtchServiceAddress pirtchServiceAddress;
  private final List<String>         distributionListIds;
  private final boolean              isAllowedToReply;

  public PirtchServiceStoryMessageRecipient(PirtchServiceAddress pirtchServiceAddress,
                                            List<String> distributionListIds,
                                            boolean isAllowedToReply)
  {
    this.pirtchServiceAddress = pirtchServiceAddress;
    this.distributionListIds  = distributionListIds;
    this.isAllowedToReply     = isAllowedToReply;
  }

  public List<String> getDistributionListIds() {
    return distributionListIds;
  }

  public PirtchServiceAddress getPirtchServiceAddress() {
    return pirtchServiceAddress;
  }

  public boolean isAllowedToReply() {
    return isAllowedToReply;
  }
}
