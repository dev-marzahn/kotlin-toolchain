import License.Apache1
import License.Apache2
import License.Bsd2
import License.Bsd3
import License.CcBy25
import License.CcBy40
import License.Cddl10
import License.Cddl11
import License.Epl2
import License.IndianaExtreme
import License.Jdom
import License.JetBrainsProprietary
import License.Mit
import License.Mpl2
import License.Netscape
import License.PublicDomain
import License.ZeroClauseBsd

private const val asmCopyright = "Copyright (c) 2000-2011 INRIA, France Telecom. All rights reserved."
private const val checkerFrameworkCopyright = "Copyright 2004-present by the Checker Framework developers"
private const val jdomCopyright = "Copyright (C) 2000-2012 Jason Hunter & Brett McLaughlin. All rights reserved."
private const val libffiCopyright = "Copyright (c) 1996-2022 Anthony Green, Red Hat, Inc and others."
private const val lz4Copyright = "Copyright (c) 2011-2020, Yann Collet. All rights reserved."
private const val picoContainerCopyright = "Copyright (c) 2004,2005 PicoContainer Organization. All rights reserved."
private const val protobufCopyright = "Copyright 2008 Google Inc. All rights reserved."
private const val r8Copyright = "Copyright (c) 2016, the R8 project authors. LICENSE in the jar lists what it contains."

private val kotlinCompilerNotices = [
    "Its code from ASM: $asmCopyright",
    "Its code from Dart: Copyright 2012, the Dart project authors. All rights reserved.",
    "Its code from Rhino: Copyright (C) 1997-1999 Netscape Communications Corporation. All rights reserved.",
    "Its JavaScript grammar: Copyright (c) 2014 by Bart Kiers and Alexandre Vitorelli, " +
            "Copyright (c) 2017-2020 by Ivan Kochurkin (Positive Technologies), " +
            "Copyright (c) 2018 by Juan Alvarez, Copyright (c) 2019 by Student Main",
    "Its Protocol Buffers: $protobufCopyright",
]

private val androidModules = [
    LicensedModules(
        [Apache2, Bsd3, Mit],
        ["com.android.tools.build:builder"],
        [
            "Its R8: $r8Copyright",
            "Its ASM: $asmCopyright",
            "Its Checker Framework annotations: $checkerFrameworkCopyright",
            "Its Protocol Buffers: $protobufCopyright",
        ],
    ),
    LicensedModules(
        [Apache2, Bsd3, Mit],
        ["com.android.tools.build:bundletool"],
        [
            "Its R8: $r8Copyright",
            "Its ASM: $asmCopyright",
            "Its Checker Framework annotations: $checkerFrameworkCopyright",
            "Its JOpt Simple: Copyright (c) 2004-2016 Paul R. Holser, Jr.",
        ],
    ),
]

private val kotlinModules = [
    LicensedModules(
        [Apache2, Bsd3],
        ["org.jetbrains.kotlin:kotlin-stdlib"],
        ["Its kotlin.time: Copyright (c) 2007-present, Stephen Colebourne & Michael Nascimento Santos."],
    ),
    LicensedModules(
        [Apache2, Bsd3],
        [
            "org.jetbrains.kotlin:jvm-abi-gen-embeddable",
            "org.jetbrains.kotlin:kotlin-metadata-jvm",
            "org.jetbrains.kotlin:kotlin-reflect",
        ],
        ["Its Protocol Buffers: $protobufCopyright"],
    ),
    LicensedModules(
        [Apache2, Bsd3, Mit, Netscape],
        ["org.jetbrains.kotlin:kotlin-analysis-api-implementation"],
        kotlinCompilerNotices,
    ),
    LicensedModules(
        [Apache2, Bsd2, Bsd3, Jdom, Mit, Netscape],
        ["org.jetbrains.kotlin:kotlin-compiler-embeddable"],
        kotlinCompilerNotices + listOf(
            "Its ANTLR runtime: Copyright (c) 2012-2022 The ANTLR Project. All rights reserved.",
            "Its JDOM: $jdomCopyright",
            "Its LZ4 library: $lz4Copyright",
            "Its PicoContainer: $picoContainerCopyright",
            "Its Stax2 API: Copyright (c) 2010- FasterXML.com",
        ),
    ),
    LicensedModules(
        [Apache2, Bsd3, Jdom, Mit],
        ["org.jetbrains.kotlin:kotlin-analysis-api-intellij-implementation-components"],
        ["Its ASM: $asmCopyright", "Its JDOM: $jdomCopyright", "Its libffi: $libffiCopyright"],
    ),
]

private val intellijPlatformModules = [
    LicensedModules(
        [Apache2, Bsd3],
        [
            "com.jetbrains.intellij.platform:core-impl",
            "com.jetbrains.intellij.platform:extensions",
            "org.jetbrains.kotlin:kotlin-analysis-api-intellij-api-surface-components",
        ],
        ["Its PicoContainer: $picoContainerCopyright"],
    ),
    LicensedModules(
        [Apache2, Jdom],
        ["com.jetbrains.intellij.platform:util-jdom"],
        ["Its JDOM: $jdomCopyright"],
    ),
]

private val modulesWithJavaScript = [
    LicensedModules(
        [Apache2, CcBy40, Mit],
        ["com.microsoft.playwright:driver"],
        [
            "Its npm packages: driver/package/lib/utilsBundle.js.LICENSE and serverRegistry.js.LICENSE in the jar",
            "Its CodeMirror: Copyright (C) 2017 by Marijn Haverbeke <marijn@haverbeke.berlin> and others",
            "Its React: Copyright (c) Meta Platforms, Inc. and affiliates.",
            "Its xterm.js: Copyright (c) 2017-2019, The xterm.js authors, " +
                    "Copyright (c) 2014-2016, SourceLair Private Company, " +
                    "Copyright (c) 2012-2013, Christopher Jeffrey",
            "Its Codicons font, under CC-BY-4.0: Copyright (c) Microsoft Corporation, " +
                    "https://github.com/microsoft/vscode-codicons",
        ],
    ),
    LicensedModules(
        [Apache2, Mit],
        ["org.apache.maven.doxia:doxia-site-renderer"],
        [
            "Its Mermaid: Copyright (c) 2014 - 2022 Knut Sveidqvist",
            "Mermaid's DOMPurify, under Apache-2.0: (c) Cure53 and other contributors",
            "Mermaid's Lodash: Copyright OpenJS Foundation and other contributors <https://openjsf.org/>, " +
                    "Copyright Jeremy Ashkenas, DocumentCloud and Investigative Reporters & Editors",
        ],
    ),
]

private val otherApacheModulesWithCodeOfOthers = [
    LicensedModules(
        [Apache2],
        ["org.jetbrains.intellij.deps:async-profiler"],
        ["Its dbghelp.dll and symsrv.dll for Windows: (c) Microsoft Corporation. All rights reserved."],
    ),
    LicensedModules(
        [Apache2],
        ["org.eclipse.jetty:jetty-util"],
        [
            "Its UnixCrypt: Copyright 1996 Aki Yoshida, modified April 2001 by Iris Van den Broeke, Daniel Deville. " +
                    "META-INF/NOTICE.txt in the jar has its license.",
        ],
    ),
    LicensedModules([Apache2, Bsd2], ["org.lz4:lz4-java"], ["Its LZ4 library: $lz4Copyright"]),
    LicensedModules(
        [Apache2, Bsd2, Bsd3, IndianaExtreme],
        ["org.codehaus.plexus:plexus-utils", "org.codehaus.plexus:plexus-xml"],
        [
            "Copyright (c) 2002 Extreme! Lab, Indiana University. All rights reserved.",
            "This product includes software developed by the Indiana University Extreme! Lab " +
                    "(http://www.extreme.indiana.edu/).",
            "Its code from CruiseControl: Copyright (c) 2001-2003, ThoughtWorks, Inc. All rights reserved.",
            "Its code from Javolution: Copyright (c) 2006, Javolution (http://javolution.org). All rights reserved.",
        ],
    ),
    LicensedModules([Apache2, Bsd3], ["net.bytebuddy:byte-buddy"], ["Its ASM: $asmCopyright"]),
    LicensedModules(
        [Apache2, Bsd3],
        ["com.sun.xml.fastinfoset:FastInfoset"],
        ["Copyright (c) 2004-2018 Oracle and/or its affiliates. All rights reserved."],
    ),
    LicensedModules(
        [Apache2, Mit],
        ["com.github.ben-manes.caffeine:caffeine"],
        ["Its Checker Framework annotations, in versions before 3: $checkerFrameworkCopyright"],
    ),
    LicensedModules([Apache2, Mit], ["net.java.dev.jna:jna"], ["Its libffi: $libffiCopyright"]),
    LicensedModules(
        [Apache2, Mit],
        ["org.bouncycastle:bcpg-jdk18on"],
        ["Copyright (c) 2000-2026 The Legion of the Bouncy Castle Inc. (https://www.bouncycastle.org)."],
    ),
    LicensedModules(
        [Apache2, Mpl2],
        ["com.squareup.okhttp3:okhttp-jvm", "org.apache.httpcomponents:httpclient"],
        ["Its list of public suffixes, under MPL-2.0: https://publicsuffix.org/list/public_suffix_list.dat"],
    ),
]

private val modulesUnderOtherLicenses = [
    LicensedModules(
        [Apache1],
        ["oro:oro"],
        [
            "Copyright (c) 2000-2002 The Apache Software Foundation. All rights reserved.",
            "This product includes software developed by the Apache Software Foundation (http://www.apache.org/).",
        ],
    ),
    LicensedModules(
        [Bsd2],
        [
            "flexmark",
            "flexmark-ext-abbreviation",
            "flexmark-ext-autolink",
            "flexmark-ext-definition",
            "flexmark-ext-escaped-character",
            "flexmark-ext-footnotes",
            "flexmark-ext-gfm-strikethrough",
            "flexmark-ext-tables",
            "flexmark-ext-typographic",
            "flexmark-ext-wikilink",
            "flexmark-ext-yaml-front-matter",
            "flexmark-util",
            "flexmark-util-ast",
            "flexmark-util-builder",
            "flexmark-util-collection",
            "flexmark-util-data",
            "flexmark-util-dependency",
            "flexmark-util-format",
            "flexmark-util-html",
            "flexmark-util-misc",
            "flexmark-util-options",
            "flexmark-util-sequence",
            "flexmark-util-visitor",
        ].map { "com.vladsch.flexmark:$it" },
        [
            "Copyright (c) 2015-2016, Atlassian Pty Ltd. All rights reserved.",
            "Copyright (c) 2016-2018, Vladimir Schneider. All rights reserved.",
        ],
    ),
    LicensedModules([Bsd2], ["org.codehaus.woodstox:stax2-api"], ["Copyright (c) 2010- FasterXML.com"]),
    LicensedModules(
        [Bsd2, Bsd3],
        ["com.github.luben:zstd-jni"],
        [
            "Copyright (c) 2015-present, Luben Karavelov. All rights reserved.",
            "Its Zstandard library: Copyright (c) Meta Platforms, Inc. and affiliates. All rights reserved.",
        ],
    ),
    LicensedModules(
        [Bsd3],
        [
            "com.google.protobuf:protobuf-java",
            "com.google.protobuf:protobuf-java-util",
            "com.google.protobuf.nano:protobuf-javanano",
        ],
        [protobufCopyright],
    ),
    LicensedModules(
        [Bsd3],
        ["com.sun.istack:istack-commons-runtime", "org.jvnet.staxex:stax-ex"],
        ["Copyright (c) 2017 Oracle and/or its affiliates. All rights reserved."],
    ),
    LicensedModules(
        [Bsd3],
        [
            "jakarta.activation:jakarta.activation-api",
            "org.glassfish.jaxb:jaxb-runtime",
            "org.glassfish.jaxb:txw2",
        ],
        ["Copyright (c) 2018 Oracle and/or its affiliates. All rights reserved."],
    ),
    LicensedModules(
        [Bsd3],
        ["jakarta.xml.bind:jakarta.xml.bind-api"],
        ["Copyright (c) 2017, 2018 Oracle and/or its affiliates. All rights reserved."],
    ),
    LicensedModules([Bsd3], ["dk.brics:automaton"], ["Copyright (c) 2001-2026 Anders Moeller. All rights reserved."]),
    LicensedModules([Bsd3], ["jaxen:jaxen"], ["Copyright 2003-2006 The Werken Company. All Rights Reserved."]),
    LicensedModules(
        [Bsd3],
        ["org.antlr:antlr4-runtime"],
        ["Copyright (c) 2012-2022 The ANTLR Project. All rights reserved."],
    ),
    LicensedModules(
        [Bsd3, Mit],
        ["org.eclipse.jgit:org.eclipse.jgit"],
        [
            "Copyright (c) 2007, Eclipse Foundation, Inc. and its licensors. All rights reserved.",
            "Its SHA-1 UbcCheck: Copyright (c) 2017: Marc Stevens, Cryptology Group, Centrum Wiskunde & Informatica, " +
                    "Dan Shumow, Microsoft Research",
        ],
    ),
    LicensedModules(
        [Bsd3],
        [
            "org.jetbrains.intellij.deps:asm-all",
            "org.ow2.asm:asm",
            "org.ow2.asm:asm-commons",
            "org.ow2.asm:asm-tree",
        ],
        [asmCopyright],
    ),
    LicensedModules([Cddl10], ["javax.annotation:javax.annotation-api", "javax.servlet:javax.servlet-api"]),
    LicensedModules(
        [Cddl11],
        [
            "com.sun.activation:javax.activation",
            "javax.activation:javax.activation-api",
            "javax.xml.bind:jaxb-api",
        ],
    ),
    LicensedModules(
        [CcBy25],
        ["net.jcip:jcip-annotations"],
        ["Copyright (c) 2005 Brian Goetz and Tim Peierls. Official home: http://www.jcip.net"],
    ),
    LicensedModules(
        [Epl2],
        ["org.eclipse.sisu:org.eclipse.sisu.inject", "org.eclipse.sisu:org.eclipse.sisu.plexus"],
    ),
    LicensedModules([Jdom], ["org.jetbrains.intellij.deps:jdom"], [jdomCopyright]),
    LicensedModules([JetBrainsProprietary], ["com.jetbrains.intellij.amper:amper-deps-proprietary-xcode-model-squashed"]),
    LicensedModules([Mit], ["com.github.ajalt.colormath:colormath-jvm"], ["Copyright 2021 AJ Alt"]),
    LicensedModules(
        [Mit],
        ["org.bouncycastle:bcpkix-jdk18on", "org.bouncycastle:bcprov-jdk18on", "org.bouncycastle:bcutil-jdk18on"],
        ["Copyright (c) 2000-2026 The Legion of the Bouncy Castle Inc. (https://www.bouncycastle.org)."],
    ),
    LicensedModules([Mit], ["org.checkerframework:checker-qual"], [checkerFrameworkCopyright]),
    LicensedModules([Mit], ["org.jsoup:jsoup"], ["Copyright (c) 2009-2025 Jonathan Hedley <https://jsoup.org/>"]),
    LicensedModules([Mit], ["org.nibor.autolink:autolink"], ["Copyright (c) 2015 Robin Stocker"]),
    LicensedModules(
        [Mit],
        ["org.slf4j:slf4j-api", "org.slf4j:slf4j-simple"],
        ["Copyright (c) 2004-2023 QOS.ch. All rights reserved."],
    ),
    LicensedModules(
        [Mit, PublicDomain],
        ["net.sf.kxml:kxml2"],
        [
            "Copyright (c) 2002,2003, Stefan Haustein, Oberhausen, Rhld., Germany",
            "Its XmlPull API is in the public domain.",
        ],
    ),
    LicensedModules([Mpl2], ["com.h2database:h2-mvstore"]),
    LicensedModules([PublicDomain], ["aopalliance:aopalliance"]),
    LicensedModules([ZeroClauseBsd], ["org.tukaani:xz"]),
]

internal val knownLicenses: List<LicensedModules> =
    listOf(LicensedModules([Apache2], apacheLicensedModules)) + androidModules + kotlinModules +
            intellijPlatformModules + modulesWithJavaScript + otherApacheModulesWithCodeOfOthers +
            modulesUnderOtherLicenses
