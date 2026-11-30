/**
 * Dezzy Native DSP & Visualizer Engine (C++20)
 * Zero-copy, zero-GC audio processing:
 *  - Complementary multi-band Mid/Side Vocal <-> Instrumental separator (Karaoke / Acapella)
 *  - 64-bit TDF-II multi-band parametric biquad EQ (Peaking/LowShelf/HighShelf/LowPass/HighPass)
 *  - Warm Sub-Bass shelf enhancement (68 Hz)
 *  - Phase-coherent Mid/Side stereo virtualizer (protects <160 Hz bass center)
 *  - Smooth output preamp + envelope soft-knee anti-clip limiter + 16-bit TPDF dither
 *  - High-speed FFT reduction and 3D spherical visualizer projection
 */

#include "dezzy_dsp.hpp"

#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <new>
#include <vector>
#include <android/log.h>

#define TAG "DezzyDSP"
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, TAG, __VA_ARGS__)

namespace {

constexpr int BANDS = 64;
constexpr int DEFAULT_SPHERE_POINTS = 950;
constexpr float GOLDEN_ANGLE = 2.399963f;
constexpr double kPi = 3.14159265358979323846;

struct SphereNode {
    float x;
    float y;
    float z;
    float lat;
};

static std::vector<SphereNode> s_spherePoints;
static bool s_initialized = false;

static void initializeSphere(int pointCount = DEFAULT_SPHERE_POINTS) {
    s_spherePoints.clear();
    s_spherePoints.reserve(pointCount);

    for (int i = 0; i < pointCount; ++i) {
        float y = 1.0f - 2.0f * (static_cast<float>(i) + 0.5f) / static_cast<float>(pointCount);
        float r = std::sqrt(std::max(0.0f, 1.0f - y * y));
        float phi = static_cast<float>(i) * GOLDEN_ANGLE;
        float x = std::cos(phi) * r;
        float z = std::sin(phi) * r;
        float lat = std::asin(std::clamp(y, -1.0f, 1.0f));
        s_spherePoints.push_back({x, y, z, lat});
    }
    s_initialized = true;
}

static void computeBiquadSection(
    dezzy::dsp::BiquadSection& section,
    int32_t typeRaw,
    double freqHz,
    double gainDb,
    double qFactor,
    bool enabled,
    double sampleRate
) noexcept {
    if (!enabled || sampleRate <= 0.0) {
        section.active = false;
        section.b0 = 1.0;
        section.b1 = 0.0;
        section.b2 = 0.0;
        section.a1 = 0.0;
        section.a2 = 0.0;
        return;
    }

    const auto type = static_cast<dezzy::dsp::FilterType>(typeRaw);
    const double safeSr = std::max(8000.0, sampleRate);
    const double safeFreq = std::clamp(freqHz, 12.0, safeSr * 0.485);
    const double safeQ = std::clamp(qFactor, 0.05, 24.0);
    const double safeGain = std::clamp(gainDb, -24.0, 24.0);

    const bool isShelfOrPeak =
        type == dezzy::dsp::FilterType::PEAKING ||
        type == dezzy::dsp::FilterType::LOW_SHELF ||
        type == dezzy::dsp::FilterType::HIGH_SHELF;

    if (isShelfOrPeak && std::abs(safeGain) < 0.01) {
        section.active = false;
        section.b0 = 1.0;
        section.b1 = 0.0;
        section.b2 = 0.0;
        section.a1 = 0.0;
        section.a2 = 0.0;
        return;
    }

    const double w0 = 2.0 * kPi * safeFreq / safeSr;
    const double cosW0 = std::cos(w0);
    const double sinW0 = std::sin(w0);
    const double alpha = sinW0 / (2.0 * safeQ);
    const double a = std::pow(10.0, safeGain / 40.0);
    const double twoSqrtAAlpha = 2.0 * std::sqrt(a) * alpha;

    double b0 = 1.0, b1 = 0.0, b2 = 0.0;
    double a0 = 1.0, a1 = 0.0, a2 = 0.0;

    switch (type) {
        case dezzy::dsp::FilterType::PEAKING:
            b0 = 1.0 + alpha * a;
            b1 = -2.0 * cosW0;
            b2 = 1.0 - alpha * a;
            a0 = 1.0 + alpha / a;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha / a;
            break;
        case dezzy::dsp::FilterType::LOW_SHELF:
            b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha);
            b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0);
            b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha);
            a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha;
            a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0);
            a2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha;
            break;
        case dezzy::dsp::FilterType::HIGH_SHELF:
            b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha);
            b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0);
            b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha);
            a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha;
            a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0);
            a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha;
            break;
        case dezzy::dsp::FilterType::LOW_PASS:
            b0 = (1.0 - cosW0) * 0.5;
            b1 = 1.0 - cosW0;
            b2 = (1.0 - cosW0) * 0.5;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha;
            break;
        case dezzy::dsp::FilterType::HIGH_PASS:
            b0 = (1.0 + cosW0) * 0.5;
            b1 = -(1.0 + cosW0);
            b2 = (1.0 + cosW0) * 0.5;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha;
            break;
        default:
            section.active = false;
            return;
    }

    if (std::abs(a0) < 1e-12 || !std::isfinite(a0)) {
        section.active = false;
        return;
    }

    const double invA0 = 1.0 / a0;
    const double nb0 = b0 * invA0;
    const double nb1 = b1 * invA0;
    const double nb2 = b2 * invA0;
    const double na1 = a1 * invA0;
    const double na2 = a2 * invA0;

    if (!std::isfinite(nb0) || !std::isfinite(nb1) || !std::isfinite(nb2) ||
        !std::isfinite(na1) || !std::isfinite(na2)) {
        section.active = false;
        return;
    }

    const bool wasActive = section.active;
    const int32_t prevType = section.lastType;

    section.b0 = nb0;
    section.b1 = nb1;
    section.b2 = nb2;
    section.a1 = na1;
    section.a2 = na2;
    section.lastType = typeRaw;
    section.active = true;

    if (!wasActive || prevType != typeRaw) {
        section.resetStates();
    }
}

inline uint32_t nextXorShift(uint32_t& s) noexcept {
    s ^= s << 13;
    s ^= s >> 17;
    s ^= s << 5;
    return s;
}

inline double tpdfDitherLsb(uint32_t& state) noexcept {
    const double u1 = static_cast<double>(nextXorShift(state) >> 16) * (1.0 / 65535.0);
    const double u2 = static_cast<double>(nextXorShift(state) >> 16) * (1.0 / 65535.0);
    return (u1 - u2) * 0.5;
}

inline double smoothStep(double edge0, double edge1, double x) noexcept {
    if (edge1 <= edge0) return x >= edge1 ? 1.0 : 0.0;
    const double t = std::clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

static void runFft512(
    double* re,
    double* im,
    const double* cosTable,
    const double* sinTable,
    const int* bitRev,
    bool inverse
) noexcept {
    constexpr int N = dezzy::dsp::kVocalFftSize;
    for (int i = 0; i < N; ++i) {
        const int j = bitRev[i];
        if (i < j) {
            std::swap(re[i], re[j]);
            std::swap(im[i], im[j]);
        }
    }
    for (int half = 1; half < N; half <<= 1) {
        const int step = half << 1;
        const int stride = N / step;
        for (int k = 0; k < half; ++k) {
            const int twIdx = k * stride;
            const double wRe = cosTable[twIdx];
            const double wIm = inverse ? -sinTable[twIdx] : sinTable[twIdx];
            for (int i = k; i < N; i += step) {
                const int j = i + half;
                const double tRe = wRe * re[j] - wIm * im[j];
                const double tIm = wRe * im[j] + wIm * re[j];
                re[j] = re[i] - tRe;
                im[j] = im[i] - tIm;
                re[i] += tRe;
                im[i] += tIm;
            }
        }
    }
    if (inverse) {
        constexpr double invN = 1.0 / static_cast<double>(N);
        for (int i = 0; i < N; ++i) {
            re[i] *= invN;
            im[i] *= invN;
        }
    }
}

/**
 * STFT Overlap-Add Spectral Azimuth & Coherence Vocal <-> Instrumental separator.
 * Operates per frequency bin (512-pt FFT, 128-sample hop, sqrt-Hann unity WOLA)
 * using normalized L/R cross-power similarity so centered vocals are removed or isolated
 * cleanly without smearing into panned stereo instruments or <165 Hz bass.
 */
inline void applyVocalSeparator(
    dezzy::dsp::AudioDspContext& ctx,
    double& sampleL,
    double& sampleR
) noexcept {
    const double mix = static_cast<double>(ctx.vocalMix);
    if (std::abs(mix) < 0.01) return;

    auto& st = ctx.vocalStft;
    st.ensureTables();

    constexpr int N = dezzy::dsp::kVocalFftSize;
    constexpr int kMask = N - 1;
    constexpr int kBins = dezzy::dsp::kVocalBins;

    st.inRingL[st.writePos] = sampleL;
    st.inRingR[st.writePos] = sampleR;
    st.writePos = (st.writePos + 1) & kMask;
    st.hopCount++;

    const double outL = st.outRingL[st.writePos];
    const double outR = st.outRingR[st.writePos];
    st.outRingL[st.writePos] = 0.0;
    st.outRingR[st.writePos] = 0.0;

    if (st.hopCount >= dezzy::dsp::kVocalHopSize) {
        st.hopCount = 0;
        for (int i = 0; i < N; ++i) {
            const int idx = (st.writePos + i) & kMask;
            const double w = st.window[i];
            st.fftRe[i] = st.inRingL[idx] * w;
            st.fftIm[i] = st.inRingR[idx] * w;
        }
        runFft512(st.fftRe.data(), st.fftIm.data(), st.cosTable.data(), st.sinTable.data(), st.bitRev.data(), false);

        for (int k = 0; k < kBins; ++k) {
            const int mk = (N - k) & kMask;
            const double a = st.fftRe[k];
            const double b = st.fftIm[k];
            const double c = st.fftRe[mk];
            const double d = st.fftIm[mk];

            const double lRe = 0.5 * (a + c);
            const double lIm = 0.5 * (b - d);
            const double rRe = 0.5 * (b + d);
            const double rIm = -0.5 * (a - c);

            st.binMidRe[k] = 0.5 * (lRe + rRe);
            st.binMidIm[k] = 0.5 * (lIm + rIm);
            st.binSideRe[k] = 0.5 * (lRe - rRe);
            st.binSideIm[k] = 0.5 * (lIm - rIm);

            const double pL = lRe * lRe + lIm * lIm;
            const double pR = rRe * rRe + rIm * rIm;
            const double crossRe = lRe * rRe + lIm * rIm;
            // Smooth cross-spectral energies prior to ratio to suppress musical noise & robotic warble
            st.binPowerLSmooth[k] += 0.45 * (pL - st.binPowerLSmooth[k]);
            st.binPowerRSmooth[k] += 0.45 * (pR - st.binPowerRSmooth[k]);
            st.binCrossSmooth[k] += 0.45 * (crossRe - st.binCrossSmooth[k]);
            const double rawPan = (2.0 * st.binCrossSmooth[k]) / (st.binPowerLSmooth[k] + st.binPowerRSmooth[k] + 1e-12);
            st.binPanRaw[k] = std::max(0.0, rawPan);
        }

        const double binHz = static_cast<double>(ctx.sampleRate) / static_cast<double>(N);
        for (int k = 0; k < kBins; ++k) {
            const double pPrev = st.binPanRaw[std::max(0, k - 1)];
            const double pCurr = st.binPanRaw[k];
            const double pNext = st.binPanRaw[std::min(kBins - 1, k + 1)];
            const double freqSmoothed = 0.2 * pPrev + 0.6 * pCurr + 0.2 * pNext;
            st.binCenterSmooth[k] += 0.55 * (freqSmoothed - st.binCenterSmooth[k]);
            const double center = std::clamp(st.binCenterSmooth[k], 0.0, 1.0);
            const double freqHz = static_cast<double>(k) * binHz;

            double outMRe = st.binMidRe[k];
            double outMIm = st.binMidIm[k];
            double outSRe = st.binSideRe[k];
            double outSIm = st.binSideIm[k];

            if (mix < 0.0) {
                const double kAmt = -mix;
                const double bassFade = ctx.vocalBassGuard
                    ? smoothStep(135.0, 220.0, freqHz)
                    : smoothStep(55.0, 130.0, freqHz);
                const double airTaper = 1.0 - 0.55 * smoothStep(5200.0, 11500.0, freqHz);
                const double vocalProb = std::pow(center, 2.2) * bassFade * airTaper;
                const double midGain = 1.0 - kAmt * (0.985 * vocalProb);
                const double sideGain = 1.0 + 0.06 * kAmt * vocalProb;
                outMRe *= midGain;
                outMIm *= midGain;
                outSRe *= sideGain;
                outSIm *= sideGain;
            } else {
                const double kAmt = mix;
                const double lowCut = smoothStep(125.0, 210.0, freqHz);
                const double airCut = 1.0 - 0.72 * smoothStep(5800.0, 12000.0, freqHz);
                const double voxMask = std::pow(center, 1.8) * (0.02 + 0.98 * lowCut) * airCut;
                const double midGain = (1.0 - kAmt) + kAmt * (1.12 * voxMask);
                const double sideGain = (1.0 - kAmt) + kAmt * (0.03 + 0.08 * voxMask);
                outMRe *= midGain;
                outMIm *= midGain;
                outSRe *= sideGain;
                outSIm *= sideGain;
            }

            const double oLRe = outMRe + outSRe;
            const double oLIm = outMIm + outSIm;
            const double oRRe = outMRe - outSRe;
            const double oRIm = outMIm - outSIm;

            if (k == 0 || k == kBins - 1) {
                st.fftRe[k] = oLRe;
                st.fftIm[k] = oRRe;
            } else {
                st.fftRe[k] = oLRe - oRIm;
                st.fftIm[k] = oLIm + oRRe;
                st.fftRe[N - k] = oLRe + oRIm;
                st.fftIm[N - k] = -oLIm + oRRe;
            }
        }

        runFft512(st.fftRe.data(), st.fftIm.data(), st.cosTable.data(), st.sinTable.data(), st.bitRev.data(), true);
        for (int i = 0; i < N; ++i) {
            const int idx = (st.writePos + i) & kMask;
            const double synW = st.window[i] * 0.5;
            st.outRingL[idx] += st.fftRe[i] * synW;
            st.outRingR[idx] += st.fftIm[i] * synW;
        }
    }

    sampleL = outL;
    sampleR = outR;
}

/**
 * Surgical 4th-order Butterworth (-24 dB/oct) Muffled / Underwater acoustic low-pass filter
 * with click-free 15 ms wet crossfade and perceived-loudness trim.
 */
inline void applyMuffledFilter(
    dezzy::dsp::AudioDspContext& ctx,
    double* chSamples,
    int channels
) noexcept {
    auto& m = ctx.muffled;
    m.currentWet += m.wetSmoothCoeff * (m.targetWet - m.currentWet);
    if (m.currentWet < 0.001 && m.targetWet < 0.001) {
        m.currentWet = 0.0;
        m.lpStage1.active = false;
        m.lpStage2.active = false;
        m.warmthBell.active = false;
        m.subClearHpf.active = false;
        return;
    }

    const double wetMix = m.currentWet;
    const double dryMix = 1.0 - wetMix;
    for (int c = 0; c < channels; ++c) {
        const double dry = chSamples[c];
        double w = dry;
        if (m.subClearHpf.active) w = m.subClearHpf.processSample(w, c);
        if (m.warmthBell.active) w = m.warmthBell.processSample(w, c);
        if (m.lpStage1.active) w = m.lpStage1.processSample(w, c);
        if (m.lpStage2.active) w = m.lpStage2.processSample(w, c);
        w *= m.gainTrim;
        chSamples[c] = dry * dryMix + w * wetMix;
    }
}

inline double tankSoftKnee(double x) noexcept {
    const double ax = std::abs(x);
    if (ax <= 0.85) return x;
    const double over = ax - 0.85;
    const double comp = 0.85 + over / (1.0 + over * 2.5);
    return x >= 0.0 ? comp : -comp;
}

inline double readModulatedDelay(const std::vector<double>& dl, int writeIdx, double extraSamples) noexcept {
    const int len = static_cast<int>(dl.size());
    const int i0 = static_cast<int>(extraSamples);
    const double frac = extraSamples - static_cast<double>(i0);
    int idx0 = writeIdx + i0;
    if (idx0 >= len) idx0 -= len;
    int idx1 = idx0 + 1;
    if (idx1 >= len) idx1 = 0;
    return dl[idx0] * (1.0 - frac) + dl[idx1] * frac;
}

/**
 * 4-channel Hadamard FDN stereo reverb with quadrature LFO pitch modulation (±5 samples @ 0.42 Hz),
 * 4 stereo early reflections, 2-stage Schroeder allpass diffusion, 115 Hz tank mud guard,
 * soft-knee tank input limiter, and click-free 25 ms fade-in/fade-out mix ramp.
 */
inline void applyStereoFdnReverb(
    dezzy::dsp::AudioDspContext& ctx,
    double& sampleL,
    double& sampleR
) noexcept {
    auto& r = ctx.reverb;
    r.currentMix += r.mixSmoothCoeff * (r.targetMix - r.currentMix);
    if (r.currentMix < 0.001 && r.targetMix < 0.001) {
        if (r.currentMix != 0.0) {
            r.currentMix = 0.0;
            r.reset();
        }
        return;
    }
    if (r.preDelayL.empty()) return;

    const double mix = r.currentMix;
    const double dryL = sampleL;
    const double dryR = sampleR;

    // 1) Pre-delay ring (42 ms capacity) + Early Reflections (4 stereo room taps)
    const int preLen = static_cast<int>(r.preDelayL.size());
    r.preDelayL[r.preDelayIdx] = tankSoftKnee(dryL);
    r.preDelayR[r.preDelayIdx] = tankSoftKnee(dryR);

    auto readPre = [preLen](const std::vector<double>& buf, int wIdx, int offset) noexcept -> double {
        int idx = wIdx - offset;
        if (idx < 0) idx += preLen;
        return buf[idx];
    };

    double pL = readPre(r.preDelayL, r.preDelayIdx, r.preDelayTapSamples);
    double pR = readPre(r.preDelayR, r.preDelayIdx, r.preDelayTapSamples);

    const double erL =
        0.38 * readPre(r.preDelayL, r.preDelayIdx, r.erTapOffsetsL[0]) +
        0.26 * readPre(r.preDelayR, r.preDelayIdx, r.erTapOffsetsL[1]) +
        0.18 * readPre(r.preDelayL, r.preDelayIdx, r.erTapOffsetsL[2]) +
        0.12 * readPre(r.preDelayR, r.preDelayIdx, r.erTapOffsetsL[3]);
    const double erR =
        0.38 * readPre(r.preDelayR, r.preDelayIdx, r.erTapOffsetsR[0]) +
        0.26 * readPre(r.preDelayL, r.preDelayIdx, r.erTapOffsetsR[1]) +
        0.18 * readPre(r.preDelayR, r.preDelayIdx, r.erTapOffsetsR[2]) +
        0.12 * readPre(r.preDelayL, r.preDelayIdx, r.erTapOffsetsR[3]);

    r.preDelayIdx = (r.preDelayIdx + 1) % preLen;

    // 2) 115 Hz 1-pole HPF on tank input so bass kicks never muddy the tail
    const double hpfInL = pL;
    const double hpfInR = pR;
    const double cleanL = r.wetHpfAlpha * (r.wetHpfStateL + hpfInL - r.wetHpfPrevInL);
    const double cleanR = r.wetHpfAlpha * (r.wetHpfStateR + hpfInR - r.wetHpfPrevInR);
    r.wetHpfPrevInL = hpfInL;
    r.wetHpfPrevInR = hpfInR;
    r.wetHpfStateL = std::abs(cleanL) < 1e-24 ? 0.0 : cleanL;
    r.wetHpfStateR = std::abs(cleanR) < 1e-24 ? 0.0 : cleanR;
    pL = r.wetHpfStateL;
    pR = r.wetHpfStateR;

    // 3) 2 cascaded Schroeder unity allpass diffusers per channel
    constexpr double kApGain = 0.56;
    for (int a = 0; a < 2; ++a) {
        auto& bL = r.apL[a];
        const int idxL = r.apIdxL[a];
        const double zL = bL[idxL];
        const double fL = pL + kApGain * zL;
        bL[idxL] = std::abs(fL) < 1e-24 ? 0.0 : fL;
        pL = zL - kApGain * fL;
        r.apIdxL[a] = (idxL + 1) % static_cast<int>(bL.size());

        auto& bR = r.apR[a];
        const int idxR = r.apIdxR[a];
        const double zR = bR[idxR];
        const double fR = pR + kApGain * zR;
        bR[idxR] = std::abs(fR) < 1e-24 ? 0.0 : fR;
        pR = zR - kApGain * fR;
        r.apIdxR[a] = (idxR + 1) % static_cast<int>(bR.size());
    }

    // 4) Advance quadrature LFO (0.42 Hz, ±5 samples on lines 0 & 2) to eliminate metallic ringing
    constexpr double kTwoPi = 6.28318530717958647692;
    r.lfoPhase += r.lfoInc;
    if (r.lfoPhase >= kTwoPi) r.lfoPhase -= kTwoPi;
    const double mod0 = 5.0 * (1.0 + std::sin(r.lfoPhase));
    const double mod2 = 5.0 * (1.0 + std::cos(r.lfoPhase));

    double dOut[4];
    const double damp = r.dampCoeff;
    const double oneMinusDamp = 1.0 - damp;
    for (int i = 0; i < dezzy::dsp::FdnReverbEngine::kChannels; ++i) {
        const auto& dl = r.delayLines[i];
        const double raw = (i == 0)
            ? readModulatedDelay(dl, r.delayIdx[i], mod0)
            : (i == 2)
                ? readModulatedDelay(dl, r.delayIdx[i], mod2)
                : dl[r.delayIdx[i]];
        const double filtered = oneMinusDamp * raw + damp * r.dampState[i];
        r.dampState[i] = std::abs(filtered) < 1e-24 ? 0.0 : filtered;
        dOut[i] = r.dampState[i];
    }

    // 5) Orthonormal 4x4 Hadamard mixing matrix (0.5 * H4) + cross stereo injection
    const double a0 = dOut[0], a1 = dOut[1], a2 = dOut[2], a3 = dOut[3];
    const double fb = r.feedbackGain;
    const double h0 = 0.5 * (a0 + a1 + a2 + a3);
    const double h1 = 0.5 * (a0 - a1 + a2 - a3);
    const double h2 = 0.5 * (a0 + a1 - a2 - a3);
    const double h3 = 0.5 * (a0 - a1 - a2 + a3);

    const double inject[4] = {
        fb * h0 + 0.35 * pL,
        fb * h1 + 0.35 * pR,
        fb * h2 + 0.25 * (pL + pR),
        fb * h3 + 0.25 * (pL - pR),
    };
    for (int i = 0; i < dezzy::dsp::FdnReverbEngine::kChannels; ++i) {
        auto& dl = r.delayLines[i];
        const int idx = r.delayIdx[i];
        dl[idx] = std::abs(inject[i]) < 1e-24 ? 0.0 : inject[i];
        r.delayIdx[i] = (idx + 1) % static_cast<int>(dl.size());
    }

    // 6) Early Reflections + Late FDN stereo decorrelated blend
    const double wetL = 0.24 * erL + 0.54 * (a0 + a2) - 0.22 * (a1 - a3);
    const double wetR = 0.24 * erR + 0.54 * (a1 + a3) + 0.22 * (a0 - a2);
    const double dryGain = 1.0 - 0.36 * mix;
    const double wetGain = 0.85 * mix;
    sampleL = dryL * dryGain + wetL * wetGain;
    sampleR = dryR * dryGain + wetR * wetGain;
}

inline void processStereoFrame(
    dezzy::dsp::AudioDspContext& ctx,
    double& sampleL,
    double& sampleR
) noexcept {
    // 0) Vocal / Instrumental Separator (before EQ/virtualizer/limiter)
    if (std::abs(ctx.vocalMix) >= 0.01f) {
        applyVocalSeparator(ctx, sampleL, sampleR);
    }

    // 1) Parametric multi-band Biquad EQ (64-bit TDF-II)
    if (ctx.eqEnabled) {
        for (int b = 0; b < ctx.activeBandCount; ++b) {
            auto& sec = ctx.bands[b];
            if (!sec.active) continue;
            sampleL = sec.processSample(sampleL, 0);
            sampleR = sec.processSample(sampleR, 1);
        }
    }

    // 1.5) Surgical 4th-order Muffled Low-Pass enclosure filter (smooth ramp-safe)
    if (ctx.muffled.targetWet > 0.0 || ctx.muffled.currentWet > 0.001) {
        double pair[2] = { sampleL, sampleR };
        applyMuffledFilter(ctx, pair, 2);
        sampleL = pair[0];
        sampleR = pair[1];
    }

    // 2) Warm analog-style sub-bass shelf (68 Hz)
    if (ctx.bassShelf.active) {
        sampleL = ctx.bassShelf.processSample(sampleL, 0);
        sampleR = ctx.bassShelf.processSample(sampleR, 1);
    }

    // 3) Phase-coherent Mid/Side Stereo Virtualizer (protects low frequencies < 160 Hz)
    if (ctx.virtualizerStrength > 0.001f) {
        const double amt = static_cast<double>(ctx.virtualizerStrength);
        const double mid = 0.5 * (sampleL + sampleR);
        const double side = 0.5 * (sampleL - sampleR);

        ctx.sideLpState += ctx.sideLpCoeff * (side - ctx.sideLpState);
        if (std::abs(ctx.sideLpState) < 1e-24) ctx.sideLpState = 0.0;
        const double sideLow = ctx.sideLpState;
        const double sideHigh = side - sideLow;

        const double widenedSide = sideLow * (1.0 - 0.18 * amt) + sideHigh * (1.0 + 0.58 * amt);
        const double balancedMid = mid * (1.0 - 0.06 * amt);
        sampleL = balancedMid + widenedSide;
        sampleR = balancedMid - widenedSide;
    }

    // 3.5) Ethereal / Concert Hall 4-channel FDN Stereo Reverb (smooth fade-safe)
    if (ctx.reverb.targetMix > 0.0 || ctx.reverb.currentMix > 0.001) {
        applyStereoFdnReverb(ctx, sampleL, sampleR);
    }

    // 4) Smooth Preamp Output Gain
    ctx.currentOutputGain += ctx.gainSmoothCoeff * (static_cast<double>(ctx.targetOutputGain) - ctx.currentOutputGain);
    sampleL *= ctx.currentOutputGain;
    sampleR *= ctx.currentOutputGain;

    // 5) 0-overshoot Peak-Hold Brickwall Limiter (no bass wave-cycle buzz, no tanh fuzz)
    if (ctx.limiterEnabled) {
        constexpr double kCeiling = 0.965; // -0.31 dBFS headroom
        const double framePeak = std::max(std::abs(sampleL), std::abs(sampleR));

        if (!std::isfinite(sampleL)) sampleL = 0.0;
        if (!std::isfinite(sampleR)) sampleR = 0.0;

        if (framePeak > kCeiling) {
            const double neededGain = kCeiling / framePeak;
            if (neededGain < ctx.limiterGain) {
                ctx.limiterGain = neededGain;
            }
            ctx.limiterHoldSamples = ctx.limiterHoldWindowSamples;
        } else if (ctx.limiterHoldSamples > 0) {
            --ctx.limiterHoldSamples;
        } else if (ctx.limiterGain < 1.0) {
            ctx.limiterGain += ctx.limiterReleaseCoeff * (1.0 - ctx.limiterGain);
            if (ctx.limiterGain > 0.9995) {
                ctx.limiterGain = 1.0;
            }
        }

        sampleL = std::clamp(sampleL * ctx.limiterGain, -kCeiling, kCeiling);
        sampleR = std::clamp(sampleR * ctx.limiterGain, -kCeiling, kCeiling);
    }
}

inline void processMultiChannelFrame(
    dezzy::dsp::AudioDspContext& ctx,
    double* chSamples,
    int channels
) noexcept {
    if (channels >= 2 && std::abs(ctx.vocalMix) >= 0.01f) {
        applyVocalSeparator(ctx, chSamples[0], chSamples[1]);
    }

    if (ctx.eqEnabled) {
        for (int b = 0; b < ctx.activeBandCount; ++b) {
            auto& sec = ctx.bands[b];
            if (!sec.active) continue;
            for (int c = 0; c < channels; ++c) {
                chSamples[c] = sec.processSample(chSamples[c], c);
            }
        }
    }

    if (ctx.muffled.targetWet > 0.0 || ctx.muffled.currentWet > 0.001) {
        applyMuffledFilter(ctx, chSamples, channels);
    }

    if (ctx.bassShelf.active) {
        for (int c = 0; c < channels; ++c) {
            chSamples[c] = ctx.bassShelf.processSample(chSamples[c], c);
        }
    }

    if (channels >= 2 && ctx.virtualizerStrength > 0.001f) {
        const double amt = static_cast<double>(ctx.virtualizerStrength);
        const double mid = 0.5 * (chSamples[0] + chSamples[1]);
        const double side = 0.5 * (chSamples[0] - chSamples[1]);
        ctx.sideLpState += ctx.sideLpCoeff * (side - ctx.sideLpState);
        if (std::abs(ctx.sideLpState) < 1e-24) ctx.sideLpState = 0.0;
        const double sideHigh = side - ctx.sideLpState;
        const double widenedSide = ctx.sideLpState * (1.0 - 0.18 * amt) + sideHigh * (1.0 + 0.58 * amt);
        const double balancedMid = mid * (1.0 - 0.06 * amt);
        chSamples[0] = balancedMid + widenedSide;
        chSamples[1] = balancedMid - widenedSide;
    }

    if (channels >= 2 && (ctx.reverb.targetMix > 0.0 || ctx.reverb.currentMix > 0.001)) {
        applyStereoFdnReverb(ctx, chSamples[0], chSamples[1]);
    }

    ctx.currentOutputGain += ctx.gainSmoothCoeff * (static_cast<double>(ctx.targetOutputGain) - ctx.currentOutputGain);
    double framePeak = 0.0;
    for (int c = 0; c < channels; ++c) {
        if (!std::isfinite(chSamples[c])) chSamples[c] = 0.0;
        chSamples[c] *= ctx.currentOutputGain;
        framePeak = std::max(framePeak, std::abs(chSamples[c]));
    }

    if (ctx.limiterEnabled) {
        constexpr double kCeiling = 0.965;
        if (framePeak > kCeiling) {
            const double neededGain = kCeiling / framePeak;
            if (neededGain < ctx.limiterGain) {
                ctx.limiterGain = neededGain;
            }
            ctx.limiterHoldSamples = ctx.limiterHoldWindowSamples;
        } else if (ctx.limiterHoldSamples > 0) {
            --ctx.limiterHoldSamples;
        } else if (ctx.limiterGain < 1.0) {
            ctx.limiterGain += ctx.limiterReleaseCoeff * (1.0 - ctx.limiterGain);
            if (ctx.limiterGain > 0.9995) {
                ctx.limiterGain = 1.0;
            }
        }
        for (int c = 0; c < channels; ++c) {
            chSamples[c] = std::clamp(chSamples[c] * ctx.limiterGain, -kCeiling, kCeiling);
        }
    }
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_dezzy_music_utils_NativeDspEngine_createAudioDspContextNative(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    auto* ctx = new (std::nothrow) dezzy::dsp::AudioDspContext();
    return reinterpret_cast<jlong>(ctx);
}

JNIEXPORT void JNICALL
Java_com_dezzy_music_utils_NativeDspEngine_destroyAudioDspContextNative(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong ctxPtr
) {
    auto* ctx = reinterpret_cast<dezzy::dsp::AudioDspContext*>(ctxPtr);
    delete ctx;
}

JNIEXPORT void JNICALL
Java_com_dezzy_music_utils_NativeDspEngine_resetAudioDspContextNative(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong ctxPtr
) {
    auto* ctx = reinterpret_cast<dezzy::dsp::AudioDspContext*>(ctxPtr);
    if (!ctx) return;
    ctx->resetPlaybackStates();
}

JNIEXPORT void JNICALL
Java_com_dezzy_music_utils_NativeDspEngine_configureAudioDspContextNative(
    JNIEnv* env,
    jobject /* thiz */,
    jlong ctxPtr,
    jint sampleRate,
    jint channels,
    jint bandCount,
    jintArray typesArray,
    jfloatArray freqsArray,
    jfloatArray gainsArray,
    jfloatArray qsArray,
    jbooleanArray enabledArray,
    jboolean eqEnabled,
    jfloat bassStrength,
    jfloat virtualizerStrength,
    jfloat outputGainDb,
    jboolean limiterEnabled,
    jfloat vocalMix,
    jboolean vocalBassGuard,
    jfloat muffledAmount,
    jfloat reverbMix,
    jfloat reverbRoomSize,
    jfloat reverbDamping
) {
    auto* ctx = reinterpret_cast<dezzy::dsp::AudioDspContext*>(ctxPtr);
    if (!ctx) return;

    const int safeSr = std::max(8000, static_cast<int>(sampleRate));
    const int safeCh = std::clamp(static_cast<int>(channels), 1, dezzy::dsp::kMaxChannels);
    const int safeBands = std::clamp(static_cast<int>(bandCount), 0, dezzy::dsp::kMaxEqBands);
    const bool formatChanged = (ctx->sampleRate != safeSr || ctx->channelCount != safeCh);

    ctx->sampleRate = safeSr;
    ctx->channelCount = safeCh;
    ctx->eqEnabled = (eqEnabled == JNI_TRUE);
    ctx->activeBandCount = safeBands;

    const double srD = static_cast<double>(safeSr);
    ctx->gainSmoothCoeff = 1.0 - std::exp(-1.0 / (0.008 * srD));
    ctx->limiterHoldWindowSamples = std::max(1, static_cast<int>(std::lround(0.045 * srD)));
    ctx->limiterReleaseCoeff = 1.0 - std::exp(-1.0 / (0.180 * srD));
    ctx->sideLpCoeff = 1.0 - std::exp((-2.0 * kPi * 160.0) / srD);

    if (formatChanged) {
        ctx->resetPlaybackStates();
    }

    const float prevMix = ctx->vocalMix;
    ctx->vocalMix = std::clamp(static_cast<float>(vocalMix), -1.0f, 1.0f);
    ctx->vocalBassGuard = (vocalBassGuard == JNI_TRUE);
    if (std::abs(ctx->vocalMix) < 0.01f && std::abs(prevMix) >= 0.01f) {
        ctx->vocalStft.reset();
    } else if (std::abs(ctx->vocalMix) >= 0.01f) {
        ctx->vocalStft.ensureTables();
    }

    ctx->bassStrength = std::clamp(static_cast<float>(bassStrength), 0.0f, 1.0f);
    ctx->virtualizerStrength = std::clamp(static_cast<float>(virtualizerStrength), 0.0f, 1.0f);

    // Muffled 4th-order Butterworth -24 dB/oct + adaptive warmth + loudness trim + smooth 15 ms ramp
    ctx->muffled.wetSmoothCoeff = 1.0 - std::exp(-1.0 / (0.015 * srD));
    ctx->muffledAmount = std::clamp(static_cast<float>(muffledAmount), 0.0f, 1.0f);
    if (ctx->muffledAmount < 0.01f) {
        ctx->muffled.targetWet = 0.0;
    } else {
        ctx->muffled.targetWet = 1.0;
        ctx->muffled.gainTrim = std::pow(10.0, (-1.2 * static_cast<double>(ctx->muffledAmount)) / 20.0);
        const double cutoffHz = 20000.0 * std::pow(360.0 / 20000.0, static_cast<double>(ctx->muffledAmount));
        computeBiquadSection(
            ctx->muffled.lpStage1,
            static_cast<int32_t>(dezzy::dsp::FilterType::LOW_PASS),
            cutoffHz,
            0.0,
            0.54119610,
            true,
            srD
        );
        computeBiquadSection(
            ctx->muffled.lpStage2,
            static_cast<int32_t>(dezzy::dsp::FilterType::LOW_PASS),
            cutoffHz,
            0.0,
            1.30656296,
            true,
            srD
        );
        const double warmthDb = 2.4 * static_cast<double>(ctx->muffledAmount) *
            (1.0 - 0.45 * static_cast<double>(ctx->bassStrength));
        computeBiquadSection(
            ctx->muffled.warmthBell,
            static_cast<int32_t>(dezzy::dsp::FilterType::PEAKING),
            185.0,
            warmthDb,
            0.85,
            true,
            srD
        );
        computeBiquadSection(
            ctx->muffled.subClearHpf,
            static_cast<int32_t>(dezzy::dsp::FilterType::HIGH_PASS),
            24.0,
            0.0,
            0.70710678,
            true,
            srD
        );
    }

    // Stereo 4-channel Hadamard FDN Reverb (smooth ramp-safe fade out when turned off)
    ctx->reverbMix = std::clamp(static_cast<float>(reverbMix), 0.0f, 1.0f);
    ctx->reverbRoomSize = std::clamp(static_cast<float>(reverbRoomSize), 0.0f, 1.0f);
    ctx->reverbDamping = std::clamp(static_cast<float>(reverbDamping), 0.0f, 1.0f);
    if (ctx->reverbMix < 0.01f) {
        ctx->reverb.targetMix = 0.0;
    } else {
        ctx->reverb.prepare(safeSr);
        ctx->reverb.targetMix = static_cast<double>(ctx->reverbMix);
        ctx->reverb.feedbackGain = 0.48 + 0.42 * static_cast<double>(ctx->reverbRoomSize);
        ctx->reverb.dampCoeff = 0.08 + 0.70 * static_cast<double>(ctx->reverbDamping);
    }
    const double clampedOutDb = std::clamp(static_cast<double>(outputGainDb), -15.0, 15.0);
    ctx->targetOutputGain = static_cast<float>(std::pow(10.0, clampedOutDb / 20.0));
    ctx->limiterEnabled = (limiterEnabled == JNI_TRUE);

    if (ctx->bassStrength > 0.005f) {
        computeBiquadSection(
            ctx->bassShelf,
            static_cast<int32_t>(dezzy::dsp::FilterType::LOW_SHELF),
            68.0,
            static_cast<double>(ctx->bassStrength) * 9.0,
            0.68,
            true,
            srD
        );
    } else {
        ctx->bassShelf.active = false;
    }

    if (safeBands > 0 && typesArray && freqsArray && gainsArray && qsArray && enabledArray) {
        jint* types = env->GetIntArrayElements(typesArray, nullptr);
        jfloat* freqs = env->GetFloatArrayElements(freqsArray, nullptr);
        jfloat* gains = env->GetFloatArrayElements(gainsArray, nullptr);
        jfloat* qs = env->GetFloatArrayElements(qsArray, nullptr);
        jboolean* en = env->GetBooleanArrayElements(enabledArray, nullptr);

        if (types && freqs && gains && qs && en) {
            for (int i = 0; i < safeBands; ++i) {
                computeBiquadSection(
                    ctx->bands[i],
                    types[i],
                    static_cast<double>(freqs[i]),
                    static_cast<double>(gains[i]),
                    static_cast<double>(qs[i]),
                    en[i] == JNI_TRUE,
                    srD
                );
            }
        }

        if (types) env->ReleaseIntArrayElements(typesArray, types, JNI_ABORT);
        if (freqs) env->ReleaseFloatArrayElements(freqsArray, freqs, JNI_ABORT);
        if (gains) env->ReleaseFloatArrayElements(gainsArray, gains, JNI_ABORT);
        if (qs) env->ReleaseFloatArrayElements(qsArray, qs, JNI_ABORT);
        if (en) env->ReleaseBooleanArrayElements(enabledArray, en, JNI_ABORT);
    }
}

JNIEXPORT jfloat JNICALL
Java_com_dezzy_music_utils_NativeDspEngine_processAudioDirectNative(
    JNIEnv* env,
    jobject /* thiz */,
    jlong ctxPtr,
    jobject inDirectBuffer,
    jint inOffsetBytes,
    jobject outDirectBuffer,
    jint lengthBytes,
    jboolean isFloat
) {
    auto* ctx = reinterpret_cast<dezzy::dsp::AudioDspContext*>(ctxPtr);
    if (!ctx || !inDirectBuffer || !outDirectBuffer || lengthBytes <= 0) return 0.0f;

    auto* rawIn = static_cast<uint8_t*>(env->GetDirectBufferAddress(inDirectBuffer));
    auto* rawOut = static_cast<uint8_t*>(env->GetDirectBufferAddress(outDirectBuffer));
    if (!rawIn || !rawOut) return -1.0f;

    const uint8_t* inPtr = rawIn + std::max(0, static_cast<int>(inOffsetBytes));
    const int ch = std::clamp(ctx->channelCount, 1, dezzy::dsp::kMaxChannels);

    if (isFloat == JNI_TRUE) {
        const int frameBytes = ch * static_cast<int>(sizeof(float));
        const int frames = lengthBytes / frameBytes;

        if (ch == 2) {
            for (int f = 0; f < frames; ++f) {
                const int byteOff = f * frameBytes;
                float rawL = 0.0f;
                float rawR = 0.0f;
                std::memcpy(&rawL, inPtr + byteOff, sizeof(float));
                std::memcpy(&rawR, inPtr + byteOff + sizeof(float), sizeof(float));
                double sL = static_cast<double>(rawL);
                double sR = static_cast<double>(rawR);
                processStereoFrame(*ctx, sL, sR);
                const float outL = static_cast<float>(sL);
                const float outR = static_cast<float>(sR);
                std::memcpy(rawOut + byteOff, &outL, sizeof(float));
                std::memcpy(rawOut + byteOff + sizeof(float), &outR, sizeof(float));
            }
        } else {
            std::array<double, dezzy::dsp::kMaxChannels> frame{};
            for (int f = 0; f < frames; ++f) {
                const int frameByteBase = f * frameBytes;
                for (int c = 0; c < ch; ++c) {
                    float raw = 0.0f;
                    std::memcpy(&raw, inPtr + frameByteBase + c * static_cast<int>(sizeof(float)), sizeof(float));
                    frame[c] = static_cast<double>(raw);
                }
                processMultiChannelFrame(*ctx, frame.data(), ch);
                for (int c = 0; c < ch; ++c) {
                    const float out = static_cast<float>(frame[c]);
                    std::memcpy(rawOut + frameByteBase + c * static_cast<int>(sizeof(float)), &out, sizeof(float));
                }
            }
        }
    } else {
        const int frameBytes = ch * static_cast<int>(sizeof(int16_t));
        const int frames = lengthBytes / frameBytes;
        constexpr double kInv32768 = 1.0 / 32768.0;

        if (ch == 2) {
            for (int f = 0; f < frames; ++f) {
                const int byteOff = f * frameBytes;
                int16_t rawL = 0;
                int16_t rawR = 0;
                std::memcpy(&rawL, inPtr + byteOff, sizeof(int16_t));
                std::memcpy(&rawR, inPtr + byteOff + sizeof(int16_t), sizeof(int16_t));
                double sL = static_cast<double>(rawL) * kInv32768;
                double sR = static_cast<double>(rawR) * kInv32768;
                processStereoFrame(*ctx, sL, sR);

                const double dL = tpdfDitherLsb(ctx->ditherState);
                const double dR = tpdfDitherLsb(ctx->ditherState);
                const long iL = std::lround(sL * 32767.0 + dL);
                const long iR = std::lround(sR * 32767.0 + dR);
                const int16_t outL = static_cast<int16_t>(std::clamp<long>(iL, -32768L, 32767L));
                const int16_t outR = static_cast<int16_t>(std::clamp<long>(iR, -32768L, 32767L));
                std::memcpy(rawOut + byteOff, &outL, sizeof(int16_t));
                std::memcpy(rawOut + byteOff + sizeof(int16_t), &outR, sizeof(int16_t));
            }
        } else {
            std::array<double, dezzy::dsp::kMaxChannels> frame{};
            for (int f = 0; f < frames; ++f) {
                const int frameByteBase = f * frameBytes;
                for (int c = 0; c < ch; ++c) {
                    int16_t raw = 0;
                    std::memcpy(&raw, inPtr + frameByteBase + c * static_cast<int>(sizeof(int16_t)), sizeof(int16_t));
                    frame[c] = static_cast<double>(raw) * kInv32768;
                }
                processMultiChannelFrame(*ctx, frame.data(), ch);
                for (int c = 0; c < ch; ++c) {
                    const double d = tpdfDitherLsb(ctx->ditherState);
                    const long quantized = std::lround(frame[c] * 32767.0 + d);
                    const int16_t out = static_cast<int16_t>(std::clamp<long>(quantized, -32768L, 32767L));
                    std::memcpy(rawOut + frameByteBase + c * static_cast<int>(sizeof(int16_t)), &out, sizeof(int16_t));
                }
            }
        }
    }

    if (ctx->limiterEnabled && ctx->limiterGain < 0.999) {
        const float grDb = static_cast<float>(-20.0 * std::log10(std::clamp(ctx->limiterGain, 0.05, 1.0)));
        ctx->lastGainReductionDb = grDb;
        return grDb;
    }
    ctx->lastGainReductionDb = 0.0f;
    return 0.0f;
}

JNIEXPORT void JNICALL
Java_com_dezzy_music_utils_NativeDspEngine_initSphereNative(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint pointCount
) {
    initializeSphere(pointCount);
}

JNIEXPORT void JNICALL
Java_com_dezzy_music_utils_NativeDspEngine_computeSpherePointsNative(
    JNIEnv* env,
    jobject /* thiz */,
    jfloatArray outBuffer,
    jfloat timeSec,
    jfloatArray bandsArray,
    jfloat loudness,
    jfloat cx,
    jfloat cy,
    jfloat baseR,
    jfloat orbAlpha
) {
    if (!s_initialized) {
        initializeSphere(DEFAULT_SPHERE_POINTS);
    }

    const int pointCount = static_cast<int>(s_spherePoints.size());
    jfloat* out = env->GetFloatArrayElements(outBuffer, nullptr);
    jfloat* bands = env->GetFloatArrayElements(bandsArray, nullptr);

    if (!out || !bands) {
        if (out) env->ReleaseFloatArrayElements(outBuffer, out, JNI_ABORT);
        if (bands) env->ReleaseFloatArrayElements(bandsArray, bands, JNI_ABORT);
        return;
    }

    const float rotY = timeSec * 0.30f;
    const float cosR = std::cos(rotY);
    const float sinR = std::sin(rotY);
    const float dotBase = baseR * 0.016f;

    for (int i = 0; i < pointCount; ++i) {
        const auto& p = s_spherePoints[i];
        const float x1 = p.x * cosR + p.z * sinR;
        const float z1 = -p.x * sinR + p.z * cosR;
        const float y1 = p.y;

        int bandIdx = static_cast<int>(((y1 + 1.0f) * 0.5f) * (BANDS - 1));
        bandIdx = std::clamp(bandIdx, 0, BANDS - 1);
        const float band = bands[bandIdx];

        const float ripple = 1.0f + 0.055f * std::sin(p.lat * 9.0f - timeSec * 2.6f) * (0.35f + loudness) + band * 0.11f;
        const float rr = baseR * ripple;

        const float sx = cx + x1 * rr;
        const float sy = cy + y1 * rr;
        const float depth = (z1 + 1.0f) * 0.5f;

        const float alpha = std::clamp(0.22f + 0.72f * depth, 0.0f, 1.0f) * orbAlpha;
        const float radius = dotBase * (0.55f + 0.85f * depth) * (1.0f + band * 0.5f);

        const int offset = i * 4;
        out[offset + 0] = sx;
        out[offset + 1] = sy;
        out[offset + 2] = radius;
        out[offset + 3] = alpha;
    }

    env->ReleaseFloatArrayElements(outBuffer, out, 0);
    env->ReleaseFloatArrayElements(bandsArray, bands, JNI_ABORT);
}

JNIEXPORT jfloat JNICALL
Java_com_dezzy_music_utils_NativeDspEngine_processFftNative(
    JNIEnv* env,
    jobject /* thiz */,
    jbyteArray fftByteArray,
    jfloatArray inOutBands,
    jfloat prevLoudness
) {
    const jsize len = env->GetArrayLength(fftByteArray);
    const int bins = len / 2;
    if (bins < 2) return prevLoudness;

    jbyte* fft = env->GetByteArrayElements(fftByteArray, nullptr);
    jfloat* bands = env->GetFloatArrayElements(inOutBands, nullptr);

    if (!fft || !bands) {
        if (fft) env->ReleaseByteArrayElements(fftByteArray, fft, JNI_ABORT);
        if (bands) env->ReleaseFloatArrayElements(inOutBands, bands, JNI_ABORT);
        return prevLoudness;
    }

    float total = 0.0f;
    const double binsMinusOne = static_cast<double>(bins - 1);

    for (int b = 0; b < BANDS; ++b) {
        int startBin = static_cast<int>(std::pow(binsMinusOne, static_cast<double>(b) / BANDS));
        if (startBin < 1) startBin = 1;

        int endBin = static_cast<int>(std::pow(binsMinusOne, static_cast<double>(b + 1) / BANDS));
        if (endBin <= startBin) endBin = startBin + 1;
        if (endBin > bins) endBin = bins;

        float sum = 0.0f;
        int count = 0;
        for (int i = startBin; i < endBin; ++i) {
            float re = static_cast<float>(fft[2 * i]);
            float im = static_cast<float>(fft[2 * i + 1]);
            sum += std::hypot(re, im);
            count++;
        }

        float raw = (count > 0) ? (sum / static_cast<float>(count)) / 128.0f : 0.0f;
        float boosted = std::clamp(raw * (1.0f + static_cast<float>(b) * 0.025f), 0.0f, 1.0f);

        if (boosted > bands[b]) {
            bands[b] = bands[b] + (boosted - bands[b]) * 0.55f;
        } else {
            bands[b] = bands[b] * 0.86f;
        }
        total += bands[b];
    }

    float newLoudness = prevLoudness * 0.82f + std::clamp((total / static_cast<float>(BANDS)) * 3.0f, 0.0f, 1.0f) * 0.18f;

    env->ReleaseByteArrayElements(fftByteArray, fft, JNI_ABORT);
    env->ReleaseFloatArrayElements(inOutBands, bands, 0);

    return newLoudness;
}

} // extern "C"
