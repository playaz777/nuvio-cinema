"""ft.py <package> <trace>... : FrameTimeline summary of the app's own frames."""
import os,subprocess,sys
TP=os.environ.get('TRACE_PROCESSOR','trace_processor_shell')
pkg=sys.argv[1]
Q=f"""
with f as (select a.ts,a.dur,a.jank_type j,a.surface_frame_token t,a.present_type p
 from actual_frame_timeline_slice a join process pr using(upid) where pr.name glob '{pkg}*' and a.dur>0)
select count(*) n, sum(j like '%App Deadline Missed%') app_missed, sum(p='Dropped Frame') dropped,
 sum(p='Late Present') late, sum(j!='None') any_jank,
 round(percentile(dur,50)/1e6,1) p50, round(percentile(dur,90)/1e6,1) p90,
 round(percentile(dur,99)/1e6,1) p99, round(max(dur)/1e6,1) mx from f;"""
def run(t):
    r=subprocess.run([TP,'query','-c',Q,t],capture_output=True,text=True)
    if r.returncode: r=subprocess.run([TP,'-Q',Q,t],capture_output=True,text=True)
    return r.stdout.strip() or r.stderr[-600:]
from concurrent.futures import ThreadPoolExecutor
with ThreadPoolExecutor(3) as e:
    for t,o in zip(sys.argv[2:],e.map(run,sys.argv[2:])): print('##',t.split('/')[-1]); print(o)
