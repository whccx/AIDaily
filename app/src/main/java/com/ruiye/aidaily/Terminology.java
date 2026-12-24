package com.ruiye.aidaily;

import java.text.BreakIterator;
import java.util.*;
import java.util.regex.*;

/** Keep product names, model numbers, measurements and prices out of machine translation. */
final class Terminology {
    interface Engine { String apply(String source) throws Exception; }
    private static final Pattern TERM=Pattern.compile(
            "(?<![A-Za-z0-9])(?:"
            +"(?i:[0-9]+(?:[.][0-9]+)?[BM] (?:total|active)|co-pretrained|pre-trained|pretraining|fine-tuning|per Mtok|nine-figure|eight-figure|seven-figure|frontier AI model|open models?|AI models?|unreleased models?|AI monitors?|internal agents?|open[- ]weights? models?|open[- ]weights?|cloud GPUs?|code review|language models?|AI agents?|on-demand|context window|frontier models?)"
            +"|Business Premium|AA Intelligence Index|Frontier Knowledge Work|MoE|Pro|Perplexity Computer|Aleph Alpha|Sam Altman|Jensen Huang|Thinking Machines|Google DeepMind|Claude Code|Claude Conjectures|Muse (?:Glimmer|Video|Image)"
            +"|OpenAI|ChatGPT|GPT|Anthropic|Claude|Sonnet|Opus|Haiku|Mistral|Nano|Flash|DeepSeek|Gemini|Gemma|Perplexity|Meta|Llama|Kimi|Moonshot|Grok|Google|Microsoft|Apple|Mac|iPhone|iPad|Cohere|Codex|Voyager|Skydive|Muse|Qwen|Cursor|Copilot|Nemotron|PyTorch|Hugging Face|NVIDIA|GitHub|macOS|iOS|Agents API|Android|Windows|Transformer|Stable Diffusion"
            +"|[A-Z]{2,}[a-z]?|[A-Za-z]+[A-Z][A-Za-z0-9]*|[A-Za-z]+[0-9]+(?:[.][0-9]+)*"
            +"|[$£€¥]?[0-9]+(?:[.,][0-9]+)*(?:[kKMBT]|[GT]B|D|[×%])?"
            +")(?:[-‑][A-Za-z0-9.]+)*(?![a-zA-Z0-9])");
    private static final Pattern SLOT=Pattern.compile("(?i)XYZ\\s*([0-9]{3})");
    private static String glossary(String s) {
        String lower=s.toLowerCase(Locale.ROOT);
        if(lower.endsWith(" total")) return "总参数 "+s.split(" ")[0];
        if(lower.endsWith(" active")) return "激活参数 "+s.split(" ")[0];
        return switch(lower) {
            case "co-pretrained" -> "联合预训练";
            case "pre-trained" -> "预训练的";
            case "pretraining" -> "预训练";
            case "fine-tuning" -> "微调";
            case "per mtok" -> "每百万 Token";
            case "nine-figure" -> "九位数";
            case "eight-figure" -> "八位数";
            case "seven-figure" -> "七位数";
            case "frontier ai model" -> "前沿 AI 模型";
            case "open model","open models" -> "开放模型";
            case "ai model","ai models" -> "AI 模型";
            case "unreleased model","unreleased models" -> "尚未发布的模型";
            case "ai monitor","ai monitors" -> "AI 监控器";
            case "internal agent","internal agents" -> "内部智能体";
            case "open-weight model","open-weight models","open-weights model","open-weights models" -> "开放权重模型";
            case "open-weight","open-weights","open weights" -> "开放权重";
            case "code review" -> "代码审查";
            case "cloud gpu","cloud gpus" -> "云端 GPU";
            case "language model","language models" -> "语言模型";
            case "ai agent","ai agents" -> "AI 智能体";
            case "on-demand" -> "按需";
            case "context window" -> "上下文窗口";
            case "frontier model","frontier models" -> "前沿模型";
            default -> s;
        };
    }
    static String translate(String text,Engine engine) throws Exception {
        BreakIterator sentences=BreakIterator.getSentenceInstance(Locale.US);
        sentences.setText(text);
        StringBuilder out=new StringBuilder();
        int start=sentences.first();
        for(int end=sentences.next();end!=BreakIterator.DONE;start=end,end=sentences.next()){
            String s=text.substring(start,end).trim();
            if(s.isEmpty()) continue;
            out.append(sentence(s,engine));
        }
        return out.toString().trim();
    }
    private static String sentence(String s,Engine engine) throws Exception {
        Matcher m=TERM.matcher(s);
        List<String> terms=new ArrayList<>();
        StringBuffer masked=new StringBuffer();
        while(m.find()) {
            m.appendReplacement(masked,"XYZ"+(100+terms.size()));
            terms.add(glossary(m.group()));
        }
        m.appendTail(masked);
        String translated=engine.apply(masked.toString());
        if(s.contains(" pitch ") && (s.contains("deal") || s.contains("model")))
            translated=translated.replace("音高","推介").replace("球场","推介");
        if(s.matches("(?i).*\\b(releases?|launches?|announces?)\\b.*")) {
            translated=translated.replace("释放","发布").replace("启动","推出");
        }
        // Never display a broken marker or silently drop an amount when the model loses a token.
        Matcher slots=SLOT.matcher(translated);
        StringBuffer clean=new StringBuffer();
        Set<Integer> seen=new HashSet<>();
        while(slots.find()) {
            int i=Integer.parseInt(slots.group(1))-100;
            if(i<0 || i>=terms.size() || !seen.add(i)) return pieces(s,engine);
            slots.appendReplacement(clean,Matcher.quoteReplacement(" "+terms.get(i)+" "));
        }
        slots.appendTail(clean);
        if(seen.size()!=terms.size() || clean.toString().toUpperCase(Locale.ROOT).contains("XYZ"))
            return pieces(s,engine);
        return format(clean.toString());
    }
    private static String pieces(String s,Engine engine) throws Exception {
        Matcher m=TERM.matcher(s);
        int start=0;
        StringBuilder out=new StringBuilder();
        while(m.find()){
            out.append(fragment(s.substring(start,m.start()),engine)).append(" ").append(glossary(m.group())).append(" ");
            start=m.end();
        }
        out.append(fragment(s.substring(start),engine));
        return format(out.toString());
    }
    private static String fragment(String s,Engine engine) throws Exception {
        s=s.trim();
        if(!LocalTranslation.english(s)) return s;
        String lower=s.toLowerCase(Locale.ROOT);
        if(lower.endsWith(" total")) return "总参数 "+s.split(" ")[0];
        if(lower.endsWith(" active")) return "激活参数 "+s.split(" ")[0];
        return switch(lower) {
            case "co-pretrained" -> "联合预训练";
            case "pre-trained" -> "预训练的";
            case "pretraining" -> "预训练";
            case "fine-tuning" -> "微调";
            case "per mtok" -> "每百万 Token";
            case "nine-figure" -> "九位数";
            case "eight-figure" -> "八位数";
            case "seven-figure" -> "七位数";
            case "frontier ai model" -> "前沿 AI 模型";
            case "open model","open models" -> "开放模型";
            case "ai model","ai models" -> "AI 模型";
            case "unreleased model","unreleased models" -> "尚未发布的模型";
            case "ai monitor","ai monitors" -> "AI 监控器";
            case "internal agent","internal agents" -> "内部智能体";
            case "releases","release","announces" -> "发布";
            case "launches" -> "推出";
            case "adds" -> "新增";
            case "and" -> "和";
            case "of","'s","’s" -> "的";
            case "the","a","an" -> "";
            default -> engine.apply(s);
        };
    }
    private static String format(String s) {
        return s.trim().replaceAll("\\s+"," ")
            .replaceAll(" +([，。！？；：、）),;:!?.])","$1")
            .replaceAll("([（(]) +","$1")
            .replaceAll("(?<=[\\p{IsHan}]) +(?=[\\p{IsHan}])","")
            .replaceAll("(?<=[0-9]) +/ +(?=[$0-9])","/")
            .replaceAll("([：；（]) +","$1")
            .replaceAll(" +（","（")
            .replace("型号","模型").replace("; ","；").replace("， ","，").replaceAll("\\.$","。");
    }
}
