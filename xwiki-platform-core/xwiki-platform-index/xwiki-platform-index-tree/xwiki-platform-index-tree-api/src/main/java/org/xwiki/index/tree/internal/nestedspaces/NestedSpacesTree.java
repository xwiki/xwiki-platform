/*
 * See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
package org.xwiki.index.tree.internal.nestedspaces;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;

import org.xwiki.component.annotation.Component;
import org.xwiki.component.annotation.InstantiationStrategy;
import org.xwiki.component.descriptor.ComponentInstantiationStrategy;
import org.xwiki.component.phase.InitializationException;
import org.xwiki.index.tree.internal.nestedpages.NestedPagesTree;
import org.xwiki.tree.Tree;
import org.xwiki.tree.TreeNode;

/**
 * The tree of nested spaces.
 * 
 * @version $Id$
 * @since 8.3M2
 * @since 7.4.5
 */
@Component(roles = {Tree.class})
@Named("nestedSpaces")
@InstantiationStrategy(ComponentInstantiationStrategy.PER_LOOKUP)
public class NestedSpacesTree extends NestedPagesTree
{
    @Inject
    @Named("wiki/nestedSpaces")
    private TreeNode nestedSpacesWikiNode;

    @Inject
    @Named("space")
    private Provider<TreeNode> spaceNodeProvider;

    @Inject
    @Named("document/nestedSpaces")
    private Provider<TreeNode> nestedSpacesDocumentNodeProvider;

    @Override
    public void initialize() throws InitializationException
    {
        this.treeNodeByNodeType.put("wiki", this.nestedSpacesWikiNode);
        // Subclasses replace these nodes before calling this method: look them up only when they didn't, as they are
        // created for each tree.
        this.treeNodeByNodeType.computeIfAbsent("space", type -> this.spaceNodeProvider.get());
        this.treeNodeByNodeType.computeIfAbsent("document", type -> this.nestedSpacesDocumentNodeProvider.get());

        super.initialize();
    }
}
