using System.Net;
using DroidCamX.Protocol;
using SIPSorcery.Net;
using SIPSorceryMedia.Abstractions;
using SIPSorceryMedia.FFmpeg;

namespace DroidCamX.WebRtc;

public sealed class DecodedVideoFrameEventArgs : EventArgs
{
    public required int Width { get; init; }
    public required int Height { get; init; }
    public required byte[] BgraPixels { get; init; }
}

/// <summary>
/// WebRTC receiver built on SIPSorcery + FFmpeg hardware/software H.264 & VP8 decoding.
/// Emits decoded BGRA frames for the WPF live preview and for the Windows Virtual Camera sink.
/// </summary>
public sealed class WebRtcReceiverService : IDisposable
{
    private RTCPeerConnection? _pc;
    private FFmpegVideoEndPoint? _videoEndPoint;

    public event EventHandler<DecodedVideoFrameEventArgs>? VideoFrameDecoded;
    public event Action<IceCandidatePayload>? LocalIceCandidateGenerated;
    public event Action<bool>? PeerConnectionStateChanged;

    public async Task<SdpPayload> HandleRemoteOfferAsync(SdpPayload offer)
    {
        ClosePeer();

        try
        {
            _videoEndPoint = new FFmpegVideoEndPoint();
            _videoEndPoint.RestrictFormats(f => f.Codec == VideoCodecsEnum.H264 || f.Codec == VideoCodecsEnum.VP8);
        }
        catch (Exception ex)
        {
            ClosePeer();
            throw new InvalidOperationException(
                $"Video decoder (FFmpeg) failed to initialize: {ex.Message}. Install FFmpeg DLLs or use USB ADB mode.",
                ex);
        }

        var config = new RTCConfiguration
        {
            iceServers = new List<RTCIceServer>() // Local LAN / USB zero-cloud by default
        };
        _pc = new RTCPeerConnection(config);

        var videoTrack = new MediaStreamTrack(
            _videoEndPoint.GetVideoSinkFormats(),
            MediaStreamStatusEnum.RecvOnly
        );
        _pc.addTrack(videoTrack);

        _pc.OnVideoFrameReceived += (IPEndPoint ep, uint timestamp, byte[] frame, VideoFormat format) =>
        {
            try
            {
                _videoEndPoint?.GotVideoFrame(ep, timestamp, frame, format);
            }
            catch { /* drop malformed frame without killing peer */ }
        };

        _videoEndPoint.OnVideoSinkDecodedSample += (byte[] sample, uint width, uint height, int stride, VideoPixelFormatsEnum pixelFormat) =>
        {
            if (sample == null || sample.Length == 0 || width == 0 || height == 0) return;
            VideoFrameDecoded?.Invoke(this, new DecodedVideoFrameEventArgs
            {
                Width = (int)width,
                Height = (int)height,
                BgraPixels = sample
            });
        };

        _pc.onicecandidate += candidate =>
        {
            if (candidate != null)
            {
                LocalIceCandidateGenerated?.Invoke(new IceCandidatePayload(
                    candidate.sdpMid ?? "0",
                    candidate.sdpMLineIndex,
                    candidate.candidate
                ));
            }
        };

        _pc.onconnectionstatechange += state =>
        {
            PeerConnectionStateChanged?.Invoke(state == RTCPeerConnectionState.connected);
        };

        var remoteDesc = new RTCSessionDescriptionInit
        {
            type = RTCSdpType.offer,
            sdp = offer.Sdp
        };
        var setResult = _pc.setRemoteDescription(remoteDesc);
        if (setResult != SetDescriptionResultEnum.OK)
        {
            throw new InvalidOperationException($"Failed to set remote WebRTC offer ({setResult}).");
        }

        var answer = _pc.createAnswer(null)
            ?? throw new InvalidOperationException("Failed to create WebRTC SDP answer.");
        await _pc.setLocalDescription(answer);

        return new SdpPayload("answer", answer.sdp);
    }

    public void AddRemoteIceCandidate(IceCandidatePayload ice)
    {
        try
        {
            _pc?.addIceCandidate(new RTCIceCandidateInit
            {
                sdpMid = ice.SdpMid,
                sdpMLineIndex = (ushort)ice.SdpMLineIndex,
                candidate = ice.Candidate
            });
        }
        catch { /* ignore late/invalid ICE candidate */ }
    }

    public void ClosePeer()
    {
        _videoEndPoint?.Dispose();
        _videoEndPoint = null;
        _pc?.close();
        _pc?.Dispose();
        _pc = null;
    }

    public void Dispose() => ClosePeer();
}
