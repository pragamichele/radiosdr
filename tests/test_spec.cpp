#include "../app/src/main/cpp/dsp/spectrum.h"
#include <cstdio>
using namespace dsp;
int main(){
  Spectrum s; double fs=2400000; s.init(2048, fs, 30, 6);
  std::vector<Cpx> x(65536); double ph=0, f=300000;
  for(int blk=0;blk<40;blk++){ for(auto&c:x){ c.r=0.5*cos(ph); c.i=0.5*sin(ph); ph+=2*PI*f/fs; } s.feed(x.data(),x.size()); }
  std::vector<float> o(2048); long long id=s.get(o.data(),2048);
  int b=0; for(int i=0;i<2048;i++) if(o[i]>o[b]) b=i;
  printf("frame %lld picco bin %d -> %.0f Hz, livello %.1f dBFS (atteso +300000 Hz, -6 dB)\n", id, b, (b-1024)*fs/2048, o[b]);
}
