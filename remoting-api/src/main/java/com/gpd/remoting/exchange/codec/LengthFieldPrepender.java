package com.gpd.remoting.exchange.codec;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandler.Sharable;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import io.netty.util.internal.ObjectUtil;

import java.nio.ByteOrder;


/**
 * Writes the transport's decimal text length prefix before the readable payload bytes.
 * The handler is sharable because its framing configuration is fixed at construction.
 */
@Sharable
public class LengthFieldPrepender extends MessageToByteEncoder<ByteBuf> {

  private final ByteOrder byteOrder;
  private final int lengthFieldLength;
  private final int lengthAdjustment;

  /**
   * Uses the default big-endian output buffer order for this encoder.
   * @param lengthFieldLength minimum width of the zero-padded decimal field
   * @param lengthAdjustment amount subtracted from the readable payload length
   */
  public LengthFieldPrepender(int lengthFieldLength, int lengthAdjustment) {
    this(ByteOrder.BIG_ENDIAN, lengthFieldLength, lengthAdjustment);
  }

  // The selected byte order is applied to the allocated output buffer. The header itself
  // is emitted as text.
  public LengthFieldPrepender(ByteOrder byteOrder, int lengthFieldLength, int lengthAdjustment) {
    ObjectUtil.checkNotNull(byteOrder, "byteOrder");
    this.byteOrder = byteOrder;
    this.lengthFieldLength = lengthFieldLength;
    this.lengthAdjustment = lengthAdjustment;
  }

  @Override
  protected void encode(ChannelHandlerContext ctx, ByteBuf msg, ByteBuf out) throws Exception {
    // The header carries the adjusted value, while the entire readable payload is copied
    // into the frame.
    int length = msg.readableBytes() - lengthAdjustment;

    if (length < 0) {
      throw new IllegalArgumentException("Adjusted frame length (" + length + ") is less than zero");
    }
    // Pad short decimal strings with leading zeros. The format width is a minimum, so the
    // configured width must accommodate the expected lengths.
    String format = "%0" + this.lengthFieldLength + "d";
    out.writeBytes(String.format(format, length).getBytes());
    // Copy from the reader index without advancing the source buffer.
    out.writeBytes(msg, msg.readerIndex(), msg.readableBytes());
  }

  @Override
  protected ByteBuf allocateBuffer(ChannelHandlerContext ctx, ByteBuf msg, boolean preferDirect)
      throws Exception {
    return super.allocateBuffer(ctx, msg, preferDirect).order(byteOrder);
  }
}
