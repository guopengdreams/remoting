package com.gpd.remoting.exchange.codec;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.LengthFieldBasedFrameDecoder;

import java.io.UnsupportedEncodingException;
import java.nio.ByteOrder;

/**
 * Uses Netty's frame assembly with this transport's decimal text length field.
 * The superclass still handles length adjustment, frame size limits, and removal of header
 * bytes.
 */
public class LengthFieldDecoder extends LengthFieldBasedFrameDecoder {

  /**
   * Configures the layout of the textual length field within a frame.
   * @param lengthFieldOffset byte offset of the field from the frame start
   * @param lengthFieldLength number of text bytes occupied by the field
   * @param lengthAdjustment correction applied by Netty to the parsed length
   */
  public LengthFieldDecoder(int maxFrameLength, int lengthFieldOffset, int lengthFieldLength,
      int lengthAdjustment, int initialBytesToStrip) {
    super(maxFrameLength, lengthFieldOffset, lengthFieldLength, lengthAdjustment,
        initialBytesToStrip);
  }

  @Override
  protected long getUnadjustedFrameLength(ByteBuf buf, int offset, int length, ByteOrder order) {
    buf = buf.order(order);
    // Read the field by absolute offset so parsing leaves the buffer's reader index
    // available to Netty's framing logic.
    byte[] dst = new byte[length];
    buf.getBytes(offset, dst);
    long frameLength;
    try {
      frameLength = Long.valueOf(new String(dst, "utf-8"));
    } catch (NumberFormatException e) {
      throw new DecoderException("unsupported lengthFieldLength: ");
    } catch (UnsupportedEncodingException e) {
      e.printStackTrace();
      throw new DecoderException("unsupported lengthFieldLength: ");
    }
    return frameLength;
  }
}
