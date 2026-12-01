import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";

function corsFor(req: Request) {
  const origin = req.headers.get("Origin");
  const allowed = (Deno.env.get("APP_ALLOWED_ORIGINS") || "https://match.beyondthebinarymedia.online")
    .split(",").map(value => value.trim()).filter(Boolean);
  return {
    "Access-Control-Allow-Origin": origin && allowed.includes(origin) ? origin : "",
    "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Vary": "Origin",
  };
}
function json(body: unknown, status: number, cors: Record<string,string>) {
  return new Response(JSON.stringify(body), {status,headers:{...cors,"Content-Type":"application/json"}});
}
function isAdvertiserSession(token: string) {
  try {
    const segment=token.split(".")[1];
    if(!segment)return false;
    const normalized=segment.replace(/-/g,"+").replace(/_/g,"/");
    const payload=JSON.parse(atob(normalized.padEnd(Math.ceil(normalized.length/4)*4,"=")));
    return payload.role==="anon" && payload.user_role==="advertiser";
  } catch { return false; }
}
Deno.serve(async (req: Request) => {
  const cors=corsFor(req), origin=req.headers.get("Origin");
  if(origin && !cors["Access-Control-Allow-Origin"])return json({error:"Origin not allowed"},403,{"Vary":"Origin"});
  if(req.method==="OPTIONS")return new Response("ok",{headers:cors});
  if(req.method!=="POST")return json({error:"Method not allowed"},405,cors);
  try {
    const url=Deno.env.get("SUPABASE_URL"),anon=Deno.env.get("SUPABASE_ANON_KEY"),service=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    const authHeader=req.headers.get("Authorization")||"",token=authHeader.replace(/^Bearer\s+/i,"");
    if(!url||!anon||!service||!token||token===authHeader)return json({error:"Authentication or server configuration is missing."},401,cors);
    const caller=createClient(url,anon,{auth:{autoRefreshToken:false,persistSession:false},global:{headers:{Authorization:`Bearer ${token}`}}});
    const {data:userData,error:userError}=await caller.auth.getUser(token);
    if(userError||!userData.user)return json({error:"Your session is invalid. Please sign in again."},401,cors);
    if(isAdvertiserSession(token))return json({error:"Advertiser accounts cannot use Match member administration."},403,cors);
    const {data:isAdmin,error:adminError}=await caller.rpc("is_match_admin");
    if(adminError||isAdmin!==true)return json({error:"Admin access denied."},403,cors);
    const body=await req.json().catch(()=>null) as {user_id?:string;action?:string;reason?:string;note?:string}|null;
    if(!body||typeof body.user_id!=="string"||!["flag","not_spam"].includes(body.action||""))return json({error:"Invalid review request."},400,cors);
    const reason=typeof body.reason==="string"?body.reason.trim():"";
    const note=typeof body.note==="string"?body.note.trim():"";
    if(body.action==="flag"&&(!["Advertising","Fake account","Selling products","Other"].includes(reason)||note.length>500))return json({error:"Choose a valid reason and keep the optional note under 500 characters."},400,cors);
    if(body.action==="not_spam"&&reason.length>500)return json({error:"Review note is too long."},400,cors);
    const admin=createClient(url,service,{auth:{autoRefreshToken:false,persistSession:false}});
    const {data:target,error:targetError}=await admin.from("app_admins").select("user_id").eq("user_id",body.user_id).maybeSingle();
    if(targetError)return json({error:"Could not verify the target account."},500,cors);
    if(target)return json({error:"Administrator accounts cannot be flagged here."},403,cors);
    const {data,error}=await admin.rpc("record_promotional_review_action",{
      p_member_id:body.user_id,p_action:body.action,p_reason:reason,p_note:note,p_actor_id:userData.user.id
    });
    if(error)return json({error:error.message||"Promotional review could not be saved."},400,cors);
    return json(data||{success:true},200,cors);
  } catch(error) {
    console.error("Promotional member review failed:",error instanceof Error?error.message:"Unknown error");
    return json({error:"Promotional review could not be completed. Please try again."},500,cors);
  }
});
