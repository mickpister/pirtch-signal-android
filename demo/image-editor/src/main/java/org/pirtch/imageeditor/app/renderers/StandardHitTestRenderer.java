package org.pirtch.imageeditor.app.renderers;

import org.pirtch.imageeditor.core.Bounds;
import org.pirtch.imageeditor.core.Renderer;

public abstract class StandardHitTestRenderer implements Renderer {

  @Override
  public boolean hitTest(float x, float y) {
    return Bounds.contains(x, y);
  }
}
