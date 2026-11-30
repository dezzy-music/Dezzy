/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0
 *
 * C++20 DSP Core Header - Real-time 64-bit TDF-II Parametric EQ, Sub-Bass,
 * Multi-Band Vocal/Instrumental Separator, Phase-Coherent Mid/Side Virtualizer,
 * Soft-Knee Limiter & FFT Spectrum.
 */

#pragma once

#include <array>
#include <cmath>
#include <complex>
#include <cstdint>
#include <vector>

namespace dezzy::dsp {

constexpr int kMaxEqBands = 32;
constexpr int kMaxChannels = 8;
constexpr int kVocalFftSize = 1024;
constexpr int kVocalHopSize = 256;
constexpr int kVocalBins = kVocalFftSize / 2 + 1;

struct StftVocalSeparator {
    std::array<double, kVocalFftSize> window{};
    std::array<double, kVocalFftSize> cosTable{};
    std::array<double, kVocalFftSize> sinTable{};
    std::array<int, kVocalFftSize> bitRev{};
    std::array<double, kVocalFftSize> inRingL{};
    std::array<double, kVocalFftSize> inRingR{};
    std::array<double, kVocalFftSize> outRingL{};
    std::array<double, kVocalFftSize> outRingR{};
    std::array<double, kVocalFftSize> fftRe{};
    std::array<double, kVocalFftSize> fftIm{};
    std::array<double, kVocalBins> binMidRe{};
    std::array<double, kVocalBins> binMidIm{};
    std::array<double, kVocalBins> binSideRe{};
    std::array<double, kVocalBins> binSideIm{};
    std::array<double, kVocalBins> binPowerLSmooth{};
    std::array<double, kVocalBins> binPowerRSmooth{};
    std::array<double, kVocalBins> binCrossSmooth{};
    std::array<double, kVocalBins> binPanRaw{};
    std::array<double, kVocalBins> binCenterSmooth{};
    int writePos = 0;
    int hopCount = 0;
    bool tablesInitialized = false;

    inline void ensureTables() noexcept {
        if (tablesInitialized) return;
        constexpr double kLocalPi = 3.14159265358979323846;
        for (int i = 0; i < kVocalFftSize; ++i) {
            window[i] = std::sin(kLocalPi * (static_cast<double>(i) + 0.5) / static_cast<double>(kVocalFftSize));
            const double angle = -2.0 * kLocalPi * static_cast<double>(i) / static_cast<double>(kVocalFftSize);
            cosTable[i] = std::cos(angle);
            sinTable[i] = std::sin(angle);
            int rev = 0;
            int x = i;
            for (int b = 0; b < 10; ++b) {
                rev = (rev << 1) | (x & 1);
                x >>= 1;
            }
            bitRev[i] = rev;
        }
        tablesInitialized = true;
    }

    inline void reset() noexcept {
        inRingL.fill(0.0);
        inRingR.fill(0.0);
        outRingL.fill(0.0);
        outRingR.fill(0.0);
        binPowerLSmooth.fill(0.0);
        binPowerRSmooth.fill(0.0);
        binCrossSmooth.fill(0.0);
        binCenterSmooth.fill(0.0);
        writePos = 0;
        hopCount = 0;
    }
};

enum class FilterType : int32_t {
    PEAKING = 0,
    LOW_SHELF = 1,
    HIGH_SHELF = 2,
    LOW_PASS = 3,
    HIGH_PASS = 4,
};

struct BiquadSection {
    double b0 = 1.0;
    double b1 = 0.0;
    double b2 = 0.0;
    double a1 = 0.0;
    double a2 = 0.0;
    bool active = false;
    std::array<double, kMaxChannels> z1{};
    std::array<double, kMaxChannels> z2{};

    int32_t lastType = -1;

    inline void resetStates() noexcept {
        z1.fill(0.0);
        z2.fill(0.0);
    }

    inline double processSample(double x, int ch) noexcept {
        const double y = b0 * x + z1[ch];
        double nextZ1 = b1 * x - a1 * y + z2[ch];
        double nextZ2 = b2 * x - a2 * y;
        if (std::abs(nextZ1) < 1e-24) nextZ1 = 0.0;
        if (std::abs(nextZ2) < 1e-24) nextZ2 = 0.0;
        z1[ch] = nextZ1;
        z2[ch] = nextZ2;
        return y;
    }
};

struct MuffledFilterState {
    BiquadSection lpStage1{};
    BiquadSection lpStage2{};
    BiquadSection warmthBell{};
    BiquadSection subClearHpf{};
    double targetWet = 0.0;
    double currentWet = 0.0;
    double wetSmoothCoeff = 0.002;
    double gainTrim = 1.0;

    inline void reset() noexcept {
        lpStage1.resetStates();
        lpStage2.resetStates();
        warmthBell.resetStates();
        subClearHpf.resetStates();
        currentWet = targetWet;
    }
};

/**
 * 4-channel Hadamard Feedback Delay Network stereo reverb with quadrature LFO delay
 * modulation, multi-tap stereo early reflections, input allpass diffusion, 115 Hz tank
 * mud-prevention HPF, and soft-knee input protection.
 */
struct FdnReverbEngine {
    static constexpr int kChannels = 4;
    // Mutually prime lengths at 44.1 kHz scaled dynamically on prepare()
    static constexpr std::array<int, kChannels> kBaseDelaySamples{1307, 1699, 2113, 2749};
    static constexpr std::array<int, 2> kBaseAllpassSamplesL{149, 211};
    static constexpr std::array<int, 2> kBaseAllpassSamplesR{163, 229};

    std::array<std::vector<double>, kChannels> delayLines{};
    std::array<int, kChannels> delayIdx{};
    std::array<double, kChannels> dampState{};

    std::vector<double> preDelayL{};
    std::vector<double> preDelayR{};
    int preDelayIdx = 0;
    int preDelayTapSamples = 600;
    std::array<int, 4> erTapOffsetsL{};
    std::array<int, 4> erTapOffsetsR{};

    std::array<std::vector<double>, 2> apL{};
    std::array<std::vector<double>, 2> apR{};
    std::array<int, 2> apIdxL{};
    std::array<int, 2> apIdxR{};

    double wetHpfPrevInL = 0.0;
    double wetHpfPrevInR = 0.0;
    double wetHpfStateL = 0.0;
    double wetHpfStateR = 0.0;
    double wetHpfAlpha = 0.985;
    double feedbackGain = 0.72;
    double dampCoeff = 0.45;
    double targetMix = 0.0;
    double currentMix = 0.0;
    double mixSmoothCoeff = 0.001;
    double lfoPhase = 0.0;
    double lfoInc = 0.00006;
    int preparedSr = 0;

    inline void prepare(int sampleRate) noexcept {
        const int safeSr = sampleRate < 8000 ? 44100 : (sampleRate > 192000 ? 192000 : sampleRate);
        if (preparedSr == safeSr && !preDelayL.empty()) return;
        preparedSr = safeSr;
        const double ratio = static_cast<double>(safeSr) / 44100.0;

        // 42 ms pre-delay ring feeds main 14 ms pre-delay + 4 stereo early-reflection taps
        const int preBufLen = std::max(64, static_cast<int>(0.042 * static_cast<double>(safeSr)));
        preDelayTapSamples = std::clamp(static_cast<int>(0.014 * static_cast<double>(safeSr)), 4, preBufLen - 2);
        preDelayL.assign(preBufLen, 0.0);
        preDelayR.assign(preBufLen, 0.0);
        preDelayIdx = 0;

        erTapOffsetsL = {
            std::clamp(static_cast<int>(0.007 * static_cast<double>(safeSr)), 1, preBufLen - 2),
            std::clamp(static_cast<int>(0.013 * static_cast<double>(safeSr)), 1, preBufLen - 2),
            std::clamp(static_cast<int>(0.022 * static_cast<double>(safeSr)), 1, preBufLen - 2),
            std::clamp(static_cast<int>(0.031 * static_cast<double>(safeSr)), 1, preBufLen - 2),
        };
        erTapOffsetsR = {
            std::clamp(static_cast<int>(0.009 * static_cast<double>(safeSr)), 1, preBufLen - 2),
            std::clamp(static_cast<int>(0.017 * static_cast<double>(safeSr)), 1, preBufLen - 2),
            std::clamp(static_cast<int>(0.025 * static_cast<double>(safeSr)), 1, preBufLen - 2),
            std::clamp(static_cast<int>(0.036 * static_cast<double>(safeSr)), 1, preBufLen - 2),
        };

        for (int i = 0; i < kChannels; ++i) {
            const int len = std::max(48, static_cast<int>(std::lround(static_cast<double>(kBaseDelaySamples[i]) * ratio)));
            delayLines[i].assign(len, 0.0);
            delayIdx[i] = 0;
            dampState[i] = 0.0;
        }
        for (int a = 0; a < 2; ++a) {
            const int lLen = std::max(16, static_cast<int>(std::lround(static_cast<double>(kBaseAllpassSamplesL[a]) * ratio)));
            const int rLen = std::max(16, static_cast<int>(std::lround(static_cast<double>(kBaseAllpassSamplesR[a]) * ratio)));
            apL[a].assign(lLen, 0.0);
            apR[a].assign(rLen, 0.0);
            apIdxL[a] = 0;
            apIdxR[a] = 0;
        }

        // ~115 Hz 1-pole HPF coeff + 0.42 Hz quadrature LFO + 25 ms mix smooth ramp
        constexpr double kLocalPi = 3.14159265358979323846;
        const double w = 2.0 * kLocalPi * 115.0 / static_cast<double>(safeSr);
        wetHpfAlpha = 1.0 / (1.0 + w);
        lfoInc = 2.0 * kLocalPi * 0.42 / static_cast<double>(safeSr);
        mixSmoothCoeff = 1.0 - std::exp(-1.0 / (0.025 * static_cast<double>(safeSr)));
        wetHpfPrevInL = 0.0;
        wetHpfPrevInR = 0.0;
        wetHpfStateL = 0.0;
        wetHpfStateR = 0.0;
    }

    inline void reset() noexcept {
        for (auto& dl : delayLines) std::fill(dl.begin(), dl.end(), 0.0);
        delayIdx.fill(0);
        dampState.fill(0.0);
        std::fill(preDelayL.begin(), preDelayL.end(), 0.0);
        std::fill(preDelayR.begin(), preDelayR.end(), 0.0);
        preDelayIdx = 0;
        for (auto& b : apL) std::fill(b.begin(), b.end(), 0.0);
        for (auto& b : apR) std::fill(b.begin(), b.end(), 0.0);
        apIdxL.fill(0);
        apIdxR.fill(0);
        wetHpfPrevInL = 0.0;
        wetHpfPrevInR = 0.0;
        wetHpfStateL = 0.0;
        wetHpfStateR = 0.0;
        currentMix = targetMix;
    }
};

struct AudioDspContext {
    int sampleRate = 44100;
    int channelCount = 2;

    // Spectral STFT Vocal / Instrumental Separator (-1.0 = Karaoke, 0.0 = Original, +1.0 = Acapella)
    float vocalMix = 0.0f;
    bool vocalBassGuard = true;
    StftVocalSeparator vocalStft{};

    // Surgical 4th-order Muffled Low-Pass + Ethereal FDN Stereo Reverb
    float muffledAmount = 0.0f;
    MuffledFilterState muffled{};
    float reverbMix = 0.0f;
    float reverbRoomSize = 0.72f;
    float reverbDamping = 0.50f;
    FdnReverbEngine reverb{};

    bool eqEnabled = false;
    int activeBandCount = 0;
    std::array<BiquadSection, kMaxEqBands> bands{};

    // Dedicated warm sub-bass shelf (68 Hz LOW_SHELF)
    float bassStrength = 0.0f;
    BiquadSection bassShelf{};

    // Phase-coherent Mid/Side stereo virtualizer (preserves low-end < 160 Hz center)
    float virtualizerStrength = 0.0f;
    double sideLpCoeff = 0.02;
    double sideLpState = 0.0;

    // Smoothed linear preamp gain
    float targetOutputGain = 1.0f;
    double currentOutputGain = 1.0;
    double gainSmoothCoeff = 0.005;

    // Peak-hold brickwall limiter (0-overshoot gain clamp + 45ms hold + 180ms smooth release)
    bool limiterEnabled = true;
    double limiterGain = 1.0;
    int limiterHoldSamples = 0;
    int limiterHoldWindowSamples = 2000;
    double limiterReleaseCoeff = 0.00012;
    float lastGainReductionDb = 0.0f;

    // Fast TPDF dither PRNG state (non-zero seed)
    uint32_t ditherState = 0x12345678u;

    inline void resetPlaybackStates() noexcept {
        vocalStft.reset();
        muffled.reset();
        reverb.reset();
        for (auto& b : bands) {
            b.resetStates();
        }
        bassShelf.resetStates();
        sideLpState = 0.0;
        limiterGain = 1.0;
        limiterHoldSamples = 0;
        currentOutputGain = static_cast<double>(targetOutputGain);
        lastGainReductionDb = 0.0f;
    }
};

struct SpectrumConfig {
    int numBands = 32;
    float minFreq = 20.0f;
    float maxFreq = 20000.0f;
    float smoothingFactor = 0.65f;
    float sampleRate = 44100.0f;
};

class AudioSpectrumProcessor {
public:
    explicit AudioSpectrumProcessor(const SpectrumConfig& config = SpectrumConfig{});
    ~AudioSpectrumProcessor() = default;

    AudioSpectrumProcessor(const AudioSpectrumProcessor&) = delete;
    AudioSpectrumProcessor& operator=(const AudioSpectrumProcessor&) = delete;
    AudioSpectrumProcessor(AudioSpectrumProcessor&&) noexcept = default;
    AudioSpectrumProcessor& operator=(AudioSpectrumProcessor&&) noexcept = default;

    void processPcm(const int16_t* pcmSamples, size_t count, float* outBands);
    void setSmoothing(float factor);

private:
    void computeFft(std::vector<std::complex<float>>& data);

    SpectrumConfig config_;
    std::vector<float> prevBands_;
    std::vector<float> hanningWindow_;
};

} // namespace dezzy::dsp
